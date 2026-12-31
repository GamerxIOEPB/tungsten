//! Thread affinity helpers for the fixed i5-7200U topology.
//!
//! The GPU driver and Mesa/PRIME threads live alongside our main render
//! thread; pinning the render thread to physical core 0 (CPU 0) and the
//! mesher (or two mesher workers) to physical core 1 (CPUs 1 and 3) keeps
//! L3 residency predictable and prevents the Linux scheduler from migrating
//! the render loop onto an SMT sibling sharing execution ports.

use std::mem::size_of;

/// Pins the calling thread to the supplied CPU set.
///
/// `cpus_ptr` must point to `count` little-endian `i32` CPU indices.
/// Returns `0` on success or `-errno` on failure (`-EINVAL` for malformed
/// arguments, `-ENOSYS` on non-Linux targets).
///
/// # Safety
/// `cpus_ptr` must be valid for reads of `count` `i32` values for the
/// duration of the call. It may be null only when `count == 0`.
#[no_mangle]
pub unsafe extern "C" fn tungsten_pin_current_thread(cpus_ptr: *const i32, count: usize) -> i32 {
    if count == 0 || count > libc::CPU_SETSIZE as usize {
        return -libc::EINVAL;
    }
    if cpus_ptr.is_null() {
        return -libc::EINVAL;
    }

    #[cfg(target_os = "linux")]
    {
        let mut set: libc::cpu_set_t = std::mem::zeroed();
        libc::CPU_ZERO(&mut set);
        for i in 0..count {
            let cpu = cpus_ptr.add(i).read_unaligned();
            if cpu < 0 || cpu >= libc::CPU_SETSIZE {
                return -libc::EINVAL;
            }
            libc::CPU_SET(cpu as usize, &mut set);
        }
        let rc = libc::sched_setaffinity(0, size_of::<libc::cpu_set_t>(), &set);
        if rc == 0 {
            0
        } else {
            let err = std::io::Error::last_os_error()
                .raw_os_error()
                .unwrap_or(libc::EIO);
            -err.abs()
        }
    }

    #[cfg(not(target_os = "linux"))]
    {
        let _ = (cpus_ptr, count);
        -libc::ENOSYS
    }
}

/// Returns the CPU the calling thread is currently running on, or a negative
/// value if the platform does not expose `sched_getcpu`.
#[no_mangle]
pub extern "C" fn tungsten_current_cpu() -> i32 {
    #[cfg(target_os = "linux")]
    {
        let cpu = unsafe { libc::sched_getcpu() };
        if cpu < 0 {
            let err = std::io::Error::last_os_error()
                .raw_os_error()
                .unwrap_or(libc::EIO);
            -err.abs()
        } else {
            cpu
        }
    }
    #[cfg(not(target_os = "linux"))]
    {
        -libc::ENOSYS
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rejects_empty_and_oversized_sets() {
        let cpu: i32 = 0;
        unsafe {
            assert_eq!(
                tungsten_pin_current_thread(std::ptr::null(), 0),
                -libc::EINVAL
            );
            assert_eq!(
                tungsten_pin_current_thread(&cpu, libc::CPU_SETSIZE as usize + 1),
                -libc::EINVAL
            );
            assert_eq!(
                tungsten_pin_current_thread(std::ptr::null(), 1),
                -libc::EINVAL
            );
            let bad: i32 = -1;
            assert_eq!(tungsten_pin_current_thread(&bad, 1), -libc::EINVAL);
            let huge: i32 = libc::CPU_SETSIZE;
            assert_eq!(tungsten_pin_current_thread(&huge, 1), -libc::EINVAL);
        }
    }

    #[cfg(target_os = "linux")]
    #[test]
    fn pins_to_an_allowed_cpu_when_available() {
        // Read our own allowed mask so the test is portable across cpusets.
        let mut allowed: libc::cpu_set_t = unsafe { std::mem::zeroed() };
        let rc = unsafe {
            libc::sched_getaffinity(0, size_of::<libc::cpu_set_t>(), &mut allowed)
        };
        if rc != 0 {
            return;
        }
        let first_allowed = (0..libc::CPU_SETSIZE as usize).find(|cpu| unsafe {
            libc::CPU_ISSET(*cpu, &allowed)
        });
        if let Some(cpu) = first_allowed {
            let value = cpu as i32;
            let result = unsafe { tungsten_pin_current_thread(&value, 1) };
            // Containers with seccomp may deny the syscall; in that case we
            // only require a clean negative error and never a panic.
            assert!(result == 0 || result < 0);
            if result == 0 {
                assert_eq!(tungsten_current_cpu(), value);
            }
        }
    }
}
