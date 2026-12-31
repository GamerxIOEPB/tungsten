//! Batched AABB sweep math for integrated-server tick loops.
//!
//! Query layout (9 f32 per query):
//! `[min_x, min_y, min_z, max_x, max_y, max_z, dx, dy, dz]`
//! where the AABB moves by `(dx, dy, dz)` over `t in [0, 1]`.
//!
//! Static box layout (6 f32 per box):
//! `[min_x, min_y, min_z, max_x, max_y, max_z]`.
//!
//! Outputs (one entry per query):
//! * `out_times`: earliest hit time in `[0, 1]`, or `-1.0` when no box hits.
//! * `out_box_indices`: index of the earliest hit box, or `-1`.
//!
//! Returns the number of queries that hit at least one box, or `-errno`.

const QUERY_STRIDE: usize = 9;
const BOX_STRIDE: usize = 6;
const NO_HIT_TIME: f32 = -1.0;

unsafe fn read_f32(ptr: *const f32, index: usize) -> f32 {
    ptr.add(index).read_unaligned()
}

/// Exact swept-AABB vs static-AABB entry time, or `None` if no hit in `[0,1]`.
///
/// Implemented as a ray cast of the query's minimum corner against the static
/// box expanded by the query's extents (Minkowski difference).
#[inline]
fn sweep_entry_time(query: &[f32; 9], box_bounds: &[f32; 6]) -> Option<f32> {
    let qmin = [query[0], query[1], query[2]];
    let qmax = [query[3], query[4], query[5]];
    let delta = [query[6], query[7], query[8]];

    let mut t_enter = 0.0f64;
    let mut t_exit = 1.0f64;

    for axis in 0..3 {
        let size = qmax[axis] as f64 - qmin[axis] as f64;
        if !(size.is_finite() && qmin[axis].is_finite() && delta[axis].is_finite()) {
            return None;
        }
        if size < 0.0 {
            return None;
        }
        let static_min = box_bounds[axis] as f64;
        let static_max = box_bounds[axis + 3] as f64;
        if !(static_min.is_finite() && static_max.is_finite()) || static_min > static_max {
            return None;
        }
        // Ray origin = qmin; ray direction = delta. Expanded static bounds:
        let lo = static_min - size;
        let hi = static_max;
        let origin = qmin[axis] as f64;
        let d = delta[axis] as f64;

        if d.abs() < 1e-12 {
            if origin < lo || origin > hi {
                return None;
            }
            continue;
        }

        let mut t0 = (lo - origin) / d;
        let mut t1 = (hi - origin) / d;
        if t0 > t1 {
            std::mem::swap(&mut t0, &mut t1);
        }
        if t0 > t_enter {
            t_enter = t0;
        }
        if t1 < t_exit {
            t_exit = t1;
        }
        if t_enter > t_exit {
            return None;
        }
    }

    if t_exit < 0.0 || t_enter > 1.0 {
        return None;
    }
    let clamped = t_enter.clamp(0.0, 1.0);
    Some(clamped as f32)
}

/// Evaluates `query_count` swept AABBs against `box_count` static boxes.
///
/// Returns the number of queries that collided, or a negative error code.
/// `out_times` and `out_box_indices` must each hold at least `query_count`
/// entries.
///
/// # Safety
/// Non-null pointers must be valid for the corresponding element counts.
#[no_mangle]
pub unsafe extern "C" fn tungsten_aabb_sweep_batch(
    queries_ptr: *const f32,
    query_count: usize,
    boxes_ptr: *const f32,
    box_count: usize,
    out_times_ptr: *mut f32,
    out_box_indices_ptr: *mut i32,
) -> i32 {
    if query_count > i32::MAX as usize || box_count > i32::MAX as usize {
        return -libc::EOVERFLOW;
    }
    if query_count == 0 {
        return 0;
    }
    if queries_ptr.is_null() || out_times_ptr.is_null() || out_box_indices_ptr.is_null() {
        return -libc::EINVAL;
    }
    if box_count > 0 && boxes_ptr.is_null() {
        return -libc::EINVAL;
    }
    if query_count > usize::MAX / QUERY_STRIDE || box_count > usize::MAX / BOX_STRIDE {
        return -libc::EOVERFLOW;
    }

    let mut boxes: Vec<[f32; 6]> = Vec::with_capacity(box_count.min(65_536));
    // Stream boxes per query when there are many; avoid a big allocation in
    // the hot path by skipping the cache when box_count is large.
    let cache_boxes = box_count <= 65_536;
    if cache_boxes {
        for b in 0..box_count {
            let base = b * BOX_STRIDE;
            let mut bounds = [0.0f32; 6];
            for k in 0..BOX_STRIDE {
                bounds[k] = read_f32(boxes_ptr, base + k);
            }
            boxes.push(bounds);
        }
    }

    let mut hits = 0i32;
    let mut query = [0.0f32; 9];
    for q in 0..query_count {
        let base = q * QUERY_STRIDE;
        for k in 0..QUERY_STRIDE {
            query[k] = read_f32(queries_ptr, base + k);
        }

        let mut best_time = f32::INFINITY;
        let mut best_box: i32 = -1;
        for b in 0..box_count {
            let time = if cache_boxes {
                sweep_entry_time(&query, &boxes[b])
            } else {
                let bbase = b * BOX_STRIDE;
                let mut bounds = [0.0f32; 6];
                for k in 0..BOX_STRIDE {
                    bounds[k] = read_f32(boxes_ptr, bbase + k);
                }
                sweep_entry_time(&query, &bounds)
            };
            if let Some(t) = time {
                if t < best_time {
                    best_time = t;
                    best_box = b as i32;
                    if t <= 0.0 {
                        break;
                    }
                }
            }
        }

        if best_box >= 0 {
            out_times_ptr.add(q).write(best_time);
            out_box_indices_ptr.add(q).write(best_box);
            hits += 1;
        } else {
            out_times_ptr.add(q).write(NO_HIT_TIME);
            out_box_indices_ptr.add(q).write(-1);
        }
    }

    hits
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn finds_earliest_hit_and_closest_index() {
        // Box 0 is far, box 1 is closer along +x.
        let boxes = [
            5.0f32, -1.0, -1.0, 6.0, 1.0, 1.0,
            2.0, 0.0, 0.0, 3.0, 1.0, 1.0,
        ];
        // Query moves from x=0..1 to x=0..4 (dx=3). Depth 0..1.
        let queries = [
            0.0f32, 0.0, 0.0, 1.0, 1.0, 1.0, 3.0, 0.0, 0.0,
        ];
        let mut times = [-9.0f32; 1];
        let mut indices = [-9i32; 1];
        let hits = unsafe {
            tungsten_aabb_sweep_batch(
                queries.as_ptr(),
                1,
                boxes.as_ptr(),
                2,
                times.as_mut_ptr(),
                indices.as_mut_ptr(),
            )
        };
        assert_eq!(hits, 1);
        assert_eq!(indices[0], 1);
        // Query max x=1 reaches box min x=2 when moved by 1 => t=1/3.
        assert!((times[0] - 1.0 / 3.0).abs() < 1e-4, "t={}", times[0]);
    }

    #[test]
    fn zero_velocity_overlap_is_hit_at_zero_and_non_overlap_misses() {
        let boxes = [0.0f32, 0.0, 0.0, 2.0, 2.0, 2.0];
        let queries = [
            0.5f32, 0.5, 0.5, 1.5, 1.5, 1.5, 0.0, 0.0, 0.0,
            5.0f32, 5.0, 5.0, 6.0, 6.0, 6.0, 0.0, 0.0, 0.0,
        ];
        let mut times = [0.0f32; 2];
        let mut indices = [0i32; 2];
        let hits = unsafe {
            tungsten_aabb_sweep_batch(
                queries.as_ptr(),
                2,
                boxes.as_ptr(),
                1,
                times.as_mut_ptr(),
                indices.as_mut_ptr(),
            )
        };
        assert_eq!(hits, 1);
        assert_eq!(times[0], 0.0);
        assert_eq!(indices[0], 0);
        assert_eq!(times[1], NO_HIT_TIME);
        assert_eq!(indices[1], -1);
    }

    #[test]
    fn rejects_bad_arguments() {
        let q = [0.0f32; 9];
        let b = [0.0f32; 6];
        let mut t = [0.0f32; 1];
        let mut i = [0i32; 1];
        unsafe {
            assert_eq!(
                tungsten_aabb_sweep_batch(
                    std::ptr::null(),
                    1,
                    b.as_ptr(),
                    1,
                    t.as_mut_ptr(),
                    i.as_mut_ptr()
                ),
                -libc::EINVAL
            );
            assert_eq!(
                tungsten_aabb_sweep_batch(
                    q.as_ptr(),
                    1,
                    std::ptr::null(),
                    1,
                    t.as_mut_ptr(),
                    i.as_mut_ptr()
                ),
                -libc::EINVAL
            );
            assert_eq!(
                tungsten_aabb_sweep_batch(
                    std::ptr::null(),
                    0,
                    std::ptr::null(),
                    0,
                    std::ptr::null_mut(),
                    std::ptr::null_mut()
                ),
                0
            );
        }
    }
}
