//! Opt-in mDNS announcement (`_meetingpanel._tcp`) so the phone app can
//! find the PC on the LAN. Discovery never authorizes: pairing stays QR.
//! Minimal responder: PTR/SRV for our service type plus the A record
//! for `meetingpanel.local` (without it, resolvers that follow the SRV
//! target got a name with no address and discovery looked dead).
//! Generic name, no congregation data.

use std::net::{Ipv4Addr, UdpSocket};
use std::path::Path;
use std::time::Duration;

const SERVICE: &str = "_meetingpanel._tcp.local";
const HOST: &str = "meetingpanel.local";

fn encode_name(name: &str, out: &mut Vec<u8>) {
    for label in name.split('.') {
        out.push(label.len() as u8);
        out.extend_from_slice(label.as_bytes());
    }
    out.push(0);
}

fn push_record(packet: &mut Vec<u8>, name: &str, rtype: u16, rdata: &[u8]) {
    encode_name(name, packet);
    packet.extend_from_slice(&rtype.to_be_bytes());
    packet.extend_from_slice(&1u16.to_be_bytes()); // IN (cache-flush bit
                                                   // deliberately unset: several PCs may announce the generic name)
    packet.extend_from_slice(&120u32.to_be_bytes());
    packet.extend_from_slice(&(rdata.len() as u16).to_be_bytes());
    packet.extend_from_slice(rdata);
}

/// PTR + SRV answers, A record in the additional section when the
/// current LAN address is known.
fn service_response(query_id: u16, port: u16, ip: Option<Ipv4Addr>) -> Vec<u8> {
    let mut packet = Vec::with_capacity(192);
    packet.extend_from_slice(&query_id.to_be_bytes());
    packet.extend_from_slice(&0x8400u16.to_be_bytes()); // response, authoritative
    packet.extend_from_slice(&0u16.to_be_bytes()); // questions
    packet.extend_from_slice(&2u16.to_be_bytes()); // answers: PTR + SRV
    packet.extend_from_slice(&0u16.to_be_bytes());
    packet.extend_from_slice(&(u16::from(ip.is_some())).to_be_bytes()); // additional: A
    let mut target = Vec::new();
    encode_name(&format!("MeetingPanel.{SERVICE}"), &mut target);
    push_record(&mut packet, SERVICE, 12, &target);
    let mut srv = Vec::new();
    srv.extend_from_slice(&0u16.to_be_bytes());
    srv.extend_from_slice(&0u16.to_be_bytes());
    srv.extend_from_slice(&port.to_be_bytes());
    encode_name(HOST, &mut srv);
    push_record(&mut packet, &format!("MeetingPanel.{SERVICE}"), 33, &srv);
    if let Some(ip) = ip {
        push_record(&mut packet, HOST, 1, &ip.octets());
    }
    packet
}

/// A answer for `meetingpanel.local` (what a resolver asks after SRV).
fn host_response(query_id: u16, ip: Ipv4Addr) -> Vec<u8> {
    let mut packet = Vec::with_capacity(64);
    packet.extend_from_slice(&query_id.to_be_bytes());
    packet.extend_from_slice(&0x8400u16.to_be_bytes());
    packet.extend_from_slice(&0u16.to_be_bytes());
    packet.extend_from_slice(&1u16.to_be_bytes()); // answers: A
    packet.extend_from_slice(&0u16.to_be_bytes());
    packet.extend_from_slice(&0u16.to_be_bytes());
    push_record(&mut packet, HOST, 1, &ip.octets());
    packet
}

#[derive(Debug, PartialEq, Eq)]
enum Query {
    Service(u16),
    HostA(u16),
}

/// Parse the first question (qname labels + qtype); None for responses,
/// other names, or malformed packets. No compression in queries.
fn parse_query(packet: &[u8]) -> Option<Query> {
    if packet.len() < 12 {
        return None;
    }
    let flags = u16::from_be_bytes([packet[2], packet[3]]);
    if flags & 0x8000 != 0 {
        return None; // not a query
    }
    let id = u16::from_be_bytes([packet[0], packet[1]]);
    let mut labels = Vec::new();
    let mut at = 12;
    loop {
        let len = *packet.get(at)? as usize;
        at += 1;
        if len == 0 {
            break;
        }
        if len > 63 || at + len > packet.len() {
            return None;
        }
        labels.push(String::from_utf8_lossy(&packet[at..at + len]).to_lowercase());
        at += len;
    }
    if at + 4 > packet.len() {
        return None;
    }
    let qtype = u16::from_be_bytes([packet[at], packet[at + 1]]);
    let name = labels.join(".");
    if name == SERVICE || name == format!("meetingpanel.{SERVICE}") {
        Some(Query::Service(id))
    } else if name == HOST && (qtype == 1 || qtype == 255) {
        Some(Query::HostA(id))
    } else {
        None
    }
}

fn current_ip() -> Option<Ipv4Addr> {
    crate::pairing::lan_ip()?.parse().ok()
}

/// Bind synchronously (so the status page can say whether discovery
/// is really up) and spawn the responder thread. Called only when
/// LAN + mDNS are enabled. Returns whether UDP 5353 bound.
pub fn spawn(port: u16, root: &Path) -> bool {
    let socket = match UdpSocket::bind(("0.0.0.0", 5353)) {
        Ok(socket) => socket,
        Err(e) => {
            crate::log_line(root, &format!(
                "mDNS: não foi possível abrir a porta 5353 ({e}); descoberta desligada, QR continua valendo."));
            return false;
        }
    };
    if let Err(e) =
        socket.join_multicast_v4(&"224.0.0.251".parse().unwrap(), &"0.0.0.0".parse().unwrap())
    {
        crate::log_line(
            root,
            &format!("mDNS: multicast recusado ({e}); respondendo só a consultas diretas."),
        );
    }
    let _ = socket.set_read_timeout(Some(Duration::from_secs(5)));
    std::thread::spawn(move || {
        let mut buffer = [0u8; 1500];
        loop {
            match socket.recv_from(&mut buffer) {
                Ok((len, _from)) => {
                    // Parse first: foreign/malformed traffic on 5353
                    // must not trigger a route lookup per packet.
                    let reply = match parse_query(&buffer[..len]) {
                        Some(Query::Service(id)) => Some(service_response(id, port, current_ip())),
                        Some(Query::HostA(id)) => current_ip().map(|ip| host_response(id, ip)),
                        None => None,
                    };
                    if let Some(reply) = reply {
                        let _ = socket.send_to(&reply, ("224.0.0.251", 5353));
                    }
                }
                Err(_) => continue,
            }
        }
    });
    true
}

#[cfg(test)]
mod tests {
    use super::*;

    fn query_packet(name: &str, qtype: u16) -> Vec<u8> {
        let mut packet = Vec::new();
        packet.extend_from_slice(&7u16.to_be_bytes());
        packet.extend_from_slice(&0u16.to_be_bytes());
        packet.extend_from_slice(&1u16.to_be_bytes());
        packet.extend_from_slice(&[0u8; 6]);
        encode_name(name, &mut packet);
        packet.extend_from_slice(&qtype.to_be_bytes());
        packet.extend_from_slice(&1u16.to_be_bytes());
        packet
    }

    #[test]
    fn service_response_has_ptr_srv_and_a() {
        let ip: Ipv4Addr = "192.168.0.10".parse().unwrap();
        let packet = service_response(7, 9387, Some(ip));
        assert_eq!(
            u16::from_be_bytes([packet[6], packet[7]]),
            2,
            "PTR+SRV answers"
        );
        assert_eq!(
            u16::from_be_bytes([packet[10], packet[11]]),
            1,
            "A additional"
        );
        let text = String::from_utf8_lossy(&packet);
        assert!(text.contains("_meetingpanel"));
        assert!(text.contains("meetingpanel"));
        assert!(packet.windows(2).any(|w| w == 9387u16.to_be_bytes()));
        assert!(
            packet.windows(4).any(|w| w == ip.octets()),
            "A rdata = current IP"
        );
        // No known address: still PTR+SRV, no bogus A.
        let packet = service_response(7, 9387, None);
        assert_eq!(u16::from_be_bytes([packet[10], packet[11]]), 0);
    }

    #[test]
    fn host_a_query_is_answered() {
        assert_eq!(
            parse_query(&query_packet("meetingpanel.local", 1)),
            Some(Query::HostA(7))
        );
        assert_eq!(
            parse_query(&query_packet("MeetingPanel.LOCAL", 255)),
            Some(Query::HostA(7))
        );
        assert_eq!(
            parse_query(&query_packet("_meetingpanel._tcp.local", 12)),
            Some(Query::Service(7))
        );
        assert_eq!(parse_query(&query_packet("other.local", 1)), None);
        assert_eq!(
            parse_query(&query_packet("meetingpanel.local", 28)),
            None,
            "AAAA not ours"
        );
        let ip: Ipv4Addr = "10.0.0.5".parse().unwrap();
        let packet = host_response(7, ip);
        assert_eq!(u16::from_be_bytes([packet[6], packet[7]]), 1);
        assert!(packet.windows(4).any(|w| w == ip.octets()));
    }
}
