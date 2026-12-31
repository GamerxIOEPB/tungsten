//! Tungsten native acceleration library.
//!
//! Pure Rust `cdylib` loaded through Java 25's Foreign Function & Memory API.
//! Every exported entry point validates its arguments defensively: Java owns
//! the off-heap `MemorySegment`s, so null/dangling pointers or short buffers
//! must produce a negative error code instead of undefined behaviour.

pub mod affinity;
pub mod collision;
pub mod culling_avx2;
pub mod packing;

/// Returned by [`tungsten_health_check`]. ASCII "TUNG".
pub const HEALTH_MAGIC: u32 = 0x5455_4E47;

/// ABI revision, incremented whenever a symbol's contract changes.
pub const ABI_VERSION: u32 = 1;

/// Cheap handshake used by `NativeBridge` after loading `libcore.so`.
///
/// Returns `HEALTH_MAGIC` so Java can confirm the freshly extracted library
/// matches the bundled mod version.
#[no_mangle]
pub extern "C" fn tungsten_health_check() -> u32 {
    HEALTH_MAGIC
}

/// ABI revision for diagnostic logging.
#[no_mangle]
pub extern "C" fn tungsten_abi_version() -> u32 {
    ABI_VERSION
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn health_check_reports_magic() {
        assert_eq!(tungsten_health_check(), 0x5455_4E47);
        assert_eq!(tungsten_abi_version(), 1);
    }
}
