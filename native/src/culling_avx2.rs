//! AVX2 batched frustum/AABB visibility tests.
//!
//! Input layout (flat, off-heap friendly):
//! * `aabbs`: `aabb_count * 6` f32 values `[min_x, min_y, min_z, max_x, max_y, max_z]`.
//! * `planes`: `plane_count * 4` f32 values `[nx, ny, nz, d]`, normalized inward
//!   facing planes. A box is outside a plane when
//!   `dot(n, center) + d + (|nx|*ex + |ny|*ey + |nz|*ez) < 0`.
//! * `out_visible`: one `u8` per AABB (`1` visible, `0` culled).
//!
//! Eight AABBs are evaluated in parallel with AVX2 lanes; the scalar tail
//! handles counts that are not a multiple of eight.

const AABB_STRIDE: usize = 6;
const PLANE_STRIDE: usize = 4;

unsafe fn read_f32(ptr: *const f32, index: usize) -> f32 {
    ptr.add(index).read_unaligned()
}

#[inline]
fn scalar_aabb_visible(aabb: &[f32; 6], planes: &[f32], plane_count: usize) -> bool {
    let (min_x, min_y, min_z, max_x, max_y, max_z) =
        (aabb[0], aabb[1], aabb[2], aabb[3], aabb[4], aabb[5]);
    if !(min_x.is_finite()
        && min_y.is_finite()
        && min_z.is_finite()
        && max_x.is_finite()
        && max_y.is_finite()
        && max_z.is_finite())
    {
        return false;
    }
    if min_x > max_x || min_y > max_y || min_z > max_z {
        return false;
    }
    let cx = (min_x + max_x) * 0.5;
    let cy = (min_y + max_y) * 0.5;
    let cz = (min_z + max_z) * 0.5;
    let ex = (max_x - min_x) * 0.5;
    let ey = (max_y - min_y) * 0.5;
    let ez = (max_z - min_z) * 0.5;
    for p in 0..plane_count {
        let base = p * PLANE_STRIDE;
        let nx = planes[base];
        let ny = planes[base + 1];
        let nz = planes[base + 2];
        let d = planes[base + 3];
        let dist = nx * cx + ny * cy + nz * cz + d;
        let radius = nx.abs() * ex + ny.abs() * ey + nz.abs() * ez;
        if dist + radius < 0.0 {
            return false;
        }
    }
    true
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2")]
unsafe fn avx2_eight_visible(
    mins_x: &[f32; 8],
    mins_y: &[f32; 8],
    mins_z: &[f32; 8],
    maxs_x: &[f32; 8],
    maxs_y: &[f32; 8],
    maxs_z: &[f32; 8],
    planes: &[f32],
    plane_count: usize,
) -> u8 {
    use std::arch::x86_64::*;

    let half = _mm256_set1_ps(0.5);
    let min_x = _mm256_loadu_ps(mins_x.as_ptr());
    let min_y = _mm256_loadu_ps(mins_y.as_ptr());
    let min_z = _mm256_loadu_ps(mins_z.as_ptr());
    let max_x = _mm256_loadu_ps(maxs_x.as_ptr());
    let max_y = _mm256_loadu_ps(maxs_y.as_ptr());
    let max_z = _mm256_loadu_ps(maxs_z.as_ptr());

    let cx = _mm256_mul_ps(_mm256_add_ps(min_x, max_x), half);
    let cy = _mm256_mul_ps(_mm256_add_ps(min_y, max_y), half);
    let cz = _mm256_mul_ps(_mm256_add_ps(min_z, max_z), half);
    let ex = _mm256_mul_ps(_mm256_sub_ps(max_x, min_x), half);
    let ey = _mm256_mul_ps(_mm256_sub_ps(max_y, min_y), half);
    let ez = _mm256_mul_ps(_mm256_sub_ps(max_z, min_z), half);

    let zero = _mm256_setzero_ps();
    let abs_mask = _mm256_castsi256_ps(_mm256_set1_epi32(0x7fff_ffff));
    let mut outside = _mm256_setzero_ps();

    for p in 0..plane_count {
        let base = p * PLANE_STRIDE;
        let nx = _mm256_set1_ps(planes[base]);
        let ny = _mm256_set1_ps(planes[base + 1]);
        let nz = _mm256_set1_ps(planes[base + 2]);
        let d = _mm256_set1_ps(planes[base + 3]);

        let mut dist = _mm256_mul_ps(nx, cx);
        dist = _mm256_add_ps(dist, _mm256_mul_ps(ny, cy));
        dist = _mm256_add_ps(dist, _mm256_mul_ps(nz, cz));
        dist = _mm256_add_ps(dist, d);

        let nabs_x = _mm256_and_ps(nx, abs_mask);
        let nabs_y = _mm256_and_ps(ny, abs_mask);
        let nabs_z = _mm256_and_ps(nz, abs_mask);
        let mut radius = _mm256_mul_ps(nabs_x, ex);
        radius = _mm256_add_ps(radius, _mm256_mul_ps(nabs_y, ey));
        radius = _mm256_add_ps(radius, _mm256_mul_ps(nabs_z, ez));

        let score = _mm256_add_ps(dist, radius);
        let is_outside = _mm256_cmp_ps::<_CMP_LT_OQ>(score, zero);
        outside = _mm256_or_ps(outside, is_outside);
    }

    // Non-finite or inverted boxes are rejected. Compute the mask of lanes
    // with at least one bad component/order violation and force them outside.
    let nan_or_bad = {
        let mut bad = _mm256_setzero_ps();
        let mx_lt = _mm256_cmp_ps::<_CMP_GT_OQ>(min_x, max_x);
        bad = _mm256_or_ps(bad, mx_lt);
        bad = _mm256_or_ps(bad, _mm256_cmp_ps::<_CMP_GT_OQ>(min_y, max_y));
        bad = _mm256_or_ps(bad, _mm256_cmp_ps::<_CMP_GT_OQ>(min_z, max_z));
        bad = _mm256_or_ps(bad, _mm256_cmp_ps::<_CMP_UNORD_Q>(min_x, max_x));
        bad = _mm256_or_ps(bad, _mm256_cmp_ps::<_CMP_UNORD_Q>(min_y, max_y));
        bad = _mm256_or_ps(bad, _mm256_cmp_ps::<_CMP_UNORD_Q>(min_z, max_z));
        bad
    };
    outside = _mm256_or_ps(outside, nan_or_bad);

    let outside_bits = _mm256_movemask_ps(outside) as u32;
    (!outside_bits & 0xff) as u8
}

/// See module docs for the buffer contract.
///
/// Returns the number of visible AABBs, or a negative error code:
/// `-EINVAL` for null/misaligned-length arguments, `-EOVERFLOW` when
/// `aabb_count` cannot fit an `i32` result.
///
/// # Safety
/// All non-null buffers must be valid for the stated number of elements.
#[no_mangle]
pub unsafe extern "C" fn tungsten_cull_frustum_batch_avx2(
    aabbs_ptr: *const f32,
    aabb_count: usize,
    planes_ptr: *const f32,
    plane_count: usize,
    out_visible_ptr: *mut u8,
    out_len: usize,
) -> i32 {
    if out_len < aabb_count {
        return -libc::EINVAL;
    }
    if aabb_count > i32::MAX as usize || plane_count > i32::MAX as usize {
        return -libc::EOVERFLOW;
    }
    if aabb_count == 0 {
        return 0;
    }
    if aabbs_ptr.is_null() || out_visible_ptr.is_null() {
        return -libc::EINVAL;
    }
    if plane_count > 0 && planes_ptr.is_null() {
        return -libc::EINVAL;
    }
    if aabb_count > usize::MAX / AABB_STRIDE || plane_count > usize::MAX / PLANE_STRIDE {
        return -libc::EOVERFLOW;
    }

    // Default everything to culled; only valid, visible boxes are set to 1.
    for i in 0..aabb_count {
        out_visible_ptr.add(i).write(0);
    }

    if plane_count == 0 {
        for i in 0..aabb_count {
            out_visible_ptr.add(i).write(1);
        }
        return aabb_count as i32;
    }

    let planes = std::slice::from_raw_parts(planes_ptr, plane_count * PLANE_STRIDE);
    let mut visible = 0i32;
    let use_avx2 = {
        #[cfg(target_arch = "x86_64")]
        {
            std::is_x86_feature_detected!("avx2")
        }
        #[cfg(not(target_arch = "x86_64"))]
        {
            false
        }
    };

    let mut index = 0usize;
    if use_avx2 {
        #[cfg(target_arch = "x86_64")]
        {
            let mut mins_x = [0.0f32; 8];
            let mut mins_y = [0.0f32; 8];
            let mut mins_z = [0.0f32; 8];
            let mut maxs_x = [0.0f32; 8];
            let mut maxs_y = [0.0f32; 8];
            let mut maxs_z = [0.0f32; 8];
            while index + 8 <= aabb_count {
                for lane in 0..8 {
                    let base = (index + lane) * AABB_STRIDE;
                    mins_x[lane] = read_f32(aabbs_ptr, base);
                    mins_y[lane] = read_f32(aabbs_ptr, base + 1);
                    mins_z[lane] = read_f32(aabbs_ptr, base + 2);
                    maxs_x[lane] = read_f32(aabbs_ptr, base + 3);
                    maxs_y[lane] = read_f32(aabbs_ptr, base + 4);
                    maxs_z[lane] = read_f32(aabbs_ptr, base + 5);
                }
                let mask = avx2_eight_visible(
                    &mins_x, &mins_y, &mins_z, &maxs_x, &maxs_y, &maxs_z, planes, plane_count,
                );
                for lane in 0..8 {
                    let vis = (mask >> lane) & 1;
                    out_visible_ptr.add(index + lane).write(vis);
                    visible += vis as i32;
                }
                index += 8;
            }
        }
    }

    // Scalar tail and generic fallback for non-AVX2 hosts.
    let mut box_buf = [0.0f32; 6];
    while index < aabb_count {
        let base = index * AABB_STRIDE;
        for k in 0..AABB_STRIDE {
            box_buf[k] = read_f32(aabbs_ptr, base + k);
        }
        let vis = scalar_aabb_visible(&box_buf, planes, plane_count);
        out_visible_ptr.add(index).write(vis as u8);
        visible += vis as i32;
        index += 1;
    }

    visible
}

#[cfg(test)]
mod tests {
    use super::*;

    // Standard [-1,1] clip-space frustum planes (inward facing).
    const FRUSTUM: [f32; 24] = [
        1.0, 0.0, 0.0, 1.0, // x >= -1
        -1.0, 0.0, 0.0, 1.0, // x <= 1
        0.0, 1.0, 0.0, 1.0, // y >= -1
        0.0, -1.0, 0.0, 1.0, // y <= 1
        0.0, 0.0, 1.0, 1.0, // z >= -1
        0.0, 0.0, -1.0, 1.0, // z <= 1
    ];

    #[test]
    fn detects_visible_and_culled_boxes_including_tail() {
        // 9 boxes: first inside, second outside +x, third outside z; rest
        // inside so the scalar tail (box 8) is exercised.
        let mut boxes = vec![
            0.0f32, 0.0, 0.0, 0.5, 0.5, 0.5, // visible
            2.0, 0.0, 0.0, 3.0, 0.5, 0.5, // culled +x
            0.0, 0.0, 2.0, 0.5, 0.5, 3.0, // culled +z
        ];
        for i in 0..5 {
            boxes.extend_from_slice(&[0.0, 0.0, 0.0, 0.25, 0.25, 0.25]);
            let _ = i;
        }
        boxes.extend_from_slice(&[-0.75, -0.75, -0.75, -0.25, -0.25, -0.25]); // 9th visible
        let count = boxes.len() / 6;
        let mut out = vec![0u8; count];
        let visible = unsafe {
            tungsten_cull_frustum_batch_avx2(
                boxes.as_ptr(),
                count,
                FRUSTUM.as_ptr(),
                FRUSTUM.len() / 4,
                out.as_mut_ptr(),
                out.len(),
            )
        };
        assert_eq!(visible, 7);
        assert_eq!(out[0], 1);
        assert_eq!(out[1], 0);
        assert_eq!(out[2], 0);
        assert_eq!(out[8], 1);
    }

    #[test]
    fn rejects_invalid_arguments() {
        let mut out = [0u8; 2];
        let aabb = [0.0f32; 6];
        unsafe {
            assert_eq!(
                tungsten_cull_frustum_batch_avx2(
                    std::ptr::null(),
                    2,
                    FRUSTUM.as_ptr(),
                    6,
                    out.as_mut_ptr(),
                    out.len()
                ),
                -libc::EINVAL
            );
            assert_eq!(
                tungsten_cull_frustum_batch_avx2(
                    aabb.as_ptr(),
                    2,
                    FRUSTUM.as_ptr(),
                    6,
                    out.as_mut_ptr(),
                    1
                ),
                -libc::EINVAL
            );
            assert_eq!(
                tungsten_cull_frustum_batch_avx2(
                    aabb.as_ptr(),
                    1,
                    std::ptr::null(),
                    6,
                    out.as_mut_ptr(),
                    out.len()
                ),
                -libc::EINVAL
            );
            // Zero boxes is valid even with null buffers.
            assert_eq!(
                tungsten_cull_frustum_batch_avx2(
                    std::ptr::null(),
                    0,
                    std::ptr::null(),
                    0,
                    std::ptr::null_mut(),
                    0
                ),
                0
            );
        }
    }

    #[test]
    fn handles_inverted_and_nan_boxes() {
        let boxes = [
            1.0f32, 0.0, 0.0, -1.0, 0.5, 0.5, // inverted
            f32::NAN, 0.0, 0.0, 0.5, 0.5, 0.5, // NaN
            0.0, 0.0, 0.0, 0.5, 0.5, 0.5,
        ];
        let mut out = [1u8; 3];
        let visible = unsafe {
            tungsten_cull_frustum_batch_avx2(
                boxes.as_ptr(),
                3,
                FRUSTUM.as_ptr(),
                6,
                out.as_mut_ptr(),
                out.len(),
            )
        };
        assert_eq!(visible, 1);
        assert_eq!(out, [0, 0, 1]);
    }
}
