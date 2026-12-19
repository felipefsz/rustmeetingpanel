//! Shared identifier generation (SEC-06h): one CSPRNG implementation
//! instead of a predictable time/pid `guid()` copied per module.

/// 16 random bytes as 32 hex chars from the OS CSPRNG (getrandom).
/// The time/pid fallback only runs if the OS RNG itself fails; ids are
/// session/file names, never authentication tokens (pairing.rs fails
/// closed for those).
pub(crate) fn guid() -> String {
    let mut bytes = [0u8; 16];
    if getrandom::fill(&mut bytes).is_err() {
        let nanos = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        bytes = (nanos ^ (std::process::id() as u128) << 64).to_be_bytes();
    }
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

#[cfg(test)]
mod tests {
    #[test]
    fn guid_is_32_hex_and_varies() {
        let a = super::guid();
        let b = super::guid();
        assert_eq!(a.len(), 32);
        assert!(a.chars().all(|c| c.is_ascii_hexdigit()));
        assert_ne!(a, b);
    }
}
