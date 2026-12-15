//! Opt-in mDNS announcement (`_meetingpanel._tcp`) so the phone app can
//! find the PC on the LAN. Discovery never authorizes: pairing stays QR.
//! Minimal responder: answers PTR queries for our service type only,
//! generic name, no congregation data.

use std::net::UdpSocket;
use std::time::Duration;

const SERVICE: &str = "_meetingpanel._tcp.local";

fn encode_name(name: &str, out: &mut Vec<u8>) {
    for label in name.split('.') {
        out.push(label.len() as u8);
        out.extend_from_slice(label.as_bytes());
    }
    out.push(0);
}

fn response(query_id: u16, port: u16) -> Vec<u8> {
    let mut packet = Vec::with_capacity(128);
    packet.extend_from_slice(&query_id.to_be_bytes());
    packet.extend_from_slice(&0x8400u16.to_be_bytes()); // response, authoritative
    packet.extend_from_slice(&0u16.to_be_bytes()); // questions
    packet.extend_from_slice(&2u16.to_be_bytes()); // answers: PTR + SRV
    packet.extend_from_slice(&0u16.to_be_bytes());
    packet.extend_from_slice(&0u16.to_be_bytes());
    // PTR: _meetingpanel._tcp.local -> MeetingPanel._meetingpanel._tcp.local
    encode_name(SERVICE, &mut packet);
    packet.extend_from_slice(&12u16.to_be_bytes());
    packet.extend_from_slice(&1u16.to_be_bytes());
    packet.extend_from_slice(&120u32.to_be_bytes());
    let mut target = Vec::new();
    encode_name(&format!("MeetingPanel.{SERVICE}"), &mut target);
    packet.extend_from_slice(&(target.len() as u16).to_be_bytes());
    packet.extend_from_slice(&target);
    // SRV: MeetingPanel._meetingpanel._tcp.local -> meetingpanel.local:port
    encode_name(&format!("MeetingPanel.{SERVICE}"), &mut packet);
    packet.extend_from_slice(&33u16.to_be_bytes());
    packet.extend_from_slice(&1u16.to_be_bytes());
    packet.extend_from_slice(&120u32.to_be_bytes());
    let mut srv = Vec::new();
    srv.extend_from_slice(&0u16.to_be_bytes());
    srv.extend_from_slice(&0u16.to_be_bytes());
    srv.extend_from_slice(&port.to_be_bytes());
    encode_name("meetingpanel.local", &mut srv);
    packet.extend_from_slice(&(srv.len() as u16).to_be_bytes());
    packet.extend_from_slice(&srv);
    packet
}

fn is_our_query(packet: &[u8]) -> Option<u16> {
    if packet.len() < 12 {
        return None;
    }
    let flags = u16::from_be_bytes([packet[2], packet[3]]);
    if flags & 0x8000 != 0 {
        return None; // not a query
    }
    let text = String::from_utf8_lossy(packet).to_lowercase();
    if text.contains("_meetingpanel") {
        Some(u16::from_be_bytes([packet[0], packet[1]]))
    } else {
        None
    }
}

/// Spawn the responder thread. Called only when LAN + mDNS are enabled.
pub fn spawn(port: u16) {
    std::thread::spawn(move || {
        let Ok(socket) = UdpSocket::bind(("0.0.0.0", 5353)) else {
            return;
        };
        let _ = socket.join_multicast_v4(
            &"224.0.0.251".parse().unwrap(),
            &"0.0.0.0".parse().unwrap(),
        );
        let _ = socket.set_read_timeout(Some(Duration::from_secs(5)));
        let mut buffer = [0u8; 1500];
        loop {
            match socket.recv_from(&mut buffer) {
                Ok((len, _from)) => {
                    if let Some(id) = is_our_query(&buffer[..len]) {
                        let _ = socket.send_to(&response(id, port), ("224.0.0.251", 5353));
                    }
                }
                Err(_) => continue,
            }
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn response_contains_service_and_port() {
        let packet = response(7, 9387);
        let text = String::from_utf8_lossy(&packet);
        assert!(text.contains("_meetingpanel"));
        assert!(packet.windows(2).any(|w| w == 9387u16.to_be_bytes()));
    }
}
