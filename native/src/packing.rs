//! Quantized compact vertex/particle packing for the 64-bit VRAM bus.
//!
//! The packed vertex format is exactly 16 bytes:
//! * bytes 0..6:   three little-endian `u16` position components mapping
//!                 `[-POS_RANGE, +POS_RANGE]` -> `[0, 65535]`
//! * bytes 6..8:   two `i8` octahedral normal components (scaled by 127)
//! * bytes 8..12:  two little-endian `i16` UV components mapping
//!                 `[-UV_RANGE, +UV_RANGE]` -> `[-32767, 32767]`
//! * bytes 12..16: four `u8` RGBA color channels (linear 0..1 -> 0..255)
//!
//! Unpacked source vertices are 12 `f32` values:
//! `[x, y, z, u, v, nx, ny, nz, r, g, b, a]` (48 bytes).
//! Particles are 13 `f32` values:
//! `[x, y, z, half_w, half_h, u0, v0, u1, v1, r, g, b, a]`.


pub const PACKED_VERTEX_BYTES: usize = 16;
pub const UNPACKED_VERTEX_FLOATS: usize = 12;
pub const PARTICLE_FLOATS: usize = 13;
pub const POS_RANGE: f32 = 8.0;
pub const UV_RANGE: f32 = 16.0;

unsafe fn read_f32(ptr: *const f32, index: usize) -> f32 {
    ptr.add(index).read_unaligned()
}

#[inline]
fn quantize_u16(value: f32, range: f32) -> u16 {
    if !value.is_finite() {
        return 0;
    }
    let normalized = ((value / range) * 0.5 + 0.5).clamp(0.0, 1.0);
    (normalized * 65535.0).round() as u16
}

#[inline]
fn quantize_i16(value: f32, range: f32) -> i16 {
    if !value.is_finite() {
        return 0;
    }
    let normalized = (value / range).clamp(-1.0, 1.0);
    (normalized * 32767.0).round() as i16
}

#[inline]
fn quantize_u8(value: f32) -> u8 {
    if !value.is_finite() {
        return 0;
    }
    (value.clamp(0.0, 1.0) * 255.0).round() as u8
}

/// Octahedral encoding of a unit normal into two signed bytes.
#[inline]
fn oct_encode(nx: f32, ny: f32, nz: f32) -> (i8, i8) {
    let (mut x, mut y, mut z) = (nx, ny, nz);
    if !(x.is_finite() && y.is_finite() && z.is_finite()) {
        return (0, 127);
    }
    let inv_l1 = 1.0 / (x.abs() + y.abs() + z.abs());
    if !inv_l1.is_finite() || inv_l1 == 0.0 {
        return (0, 127);
    }
    x *= inv_l1;
    y *= inv_l1;
    z *= inv_l1;
    if z < 0.0 {
        let ox = (1.0 - y.abs()) * if x >= 0.0 { 1.0 } else { -1.0 };
        let oy = (1.0 - x.abs()) * if y >= 0.0 { 1.0 } else { -1.0 };
        x = ox;
        y = oy;
    }
    (
        (x.clamp(-1.0, 1.0) * 127.0).round() as i8,
        (y.clamp(-1.0, 1.0) * 127.0).round() as i8,
    )
}

/// Writes one packed 16-byte vertex into `dst` (must be valid for 16 bytes).
#[inline]
unsafe fn write_vertex(dst: *mut u8, pos: [f32; 3], uv: [f32; 2], normal: [f32; 3], color: [f32; 4]) {
    let px = quantize_u16(pos[0], POS_RANGE).to_le_bytes();
    let py = quantize_u16(pos[1], POS_RANGE).to_le_bytes();
    let pz = quantize_u16(pos[2], POS_RANGE).to_le_bytes();
    let (noct_x, noct_y) = oct_encode(normal[0], normal[1], normal[2]);
    let qu = quantize_i16(uv[0], UV_RANGE).to_le_bytes();
    let qv = quantize_i16(uv[1], UV_RANGE).to_le_bytes();

    dst.add(0).write(px[0]);
    dst.add(1).write(px[1]);
    dst.add(2).write(py[0]);
    dst.add(3).write(py[1]);
    dst.add(4).write(pz[0]);
    dst.add(5).write(pz[1]);
    dst.add(6).write(noct_x as u8);
    dst.add(7).write(noct_y as u8);
    dst.add(8).write(qu[0]);
    dst.add(9).write(qu[1]);
    dst.add(10).write(qv[0]);
    dst.add(11).write(qv[1]);
    let r = quantize_u8(color[0]);
    let g = quantize_u8(color[1]);
    let b = quantize_u8(color[2]);
    let a = quantize_u8(color[3]);
    dst.add(12).write(r);
    dst.add(13).write(g);
    dst.add(14).write(b);
    dst.add(15).write(a);
}

/// Packs `vertex_count` unpacked 12-float vertices into 16-byte vertices.
///
/// `dst_len` is in bytes. Returns the number of bytes written
/// (`vertex_count * 16`) or `-errno`.
///
/// # Safety
/// `src_ptr` must be valid for `vertex_count * 12` f32 reads and `dst_ptr`
/// valid for `dst_len` byte writes.
#[no_mangle]
pub unsafe extern "C" fn tungsten_pack_vertices_16b(
    src_ptr: *const f32,
    vertex_count: usize,
    dst_ptr: *mut u8,
    dst_len: usize,
) -> i32 {
    if vertex_count > (i32::MAX as usize) / PACKED_VERTEX_BYTES {
        return -libc::EOVERFLOW;
    }
    let needed = match vertex_count.checked_mul(PACKED_VERTEX_BYTES) {
        Some(n) => n,
        None => return -libc::EOVERFLOW,
    };
    if vertex_count > usize::MAX / UNPACKED_VERTEX_FLOATS {
        return -libc::EOVERFLOW;
    }
    if vertex_count == 0 {
        return 0;
    }
    if src_ptr.is_null() || dst_ptr.is_null() || dst_len < needed {
        return -libc::EINVAL;
    }

    for i in 0..vertex_count {
        let base = i * UNPACKED_VERTEX_FLOATS;
        let pos = [
            read_f32(src_ptr, base),
            read_f32(src_ptr, base + 1),
            read_f32(src_ptr, base + 2),
        ];
        let uv = [read_f32(src_ptr, base + 3), read_f32(src_ptr, base + 4)];
        let normal = [
            read_f32(src_ptr, base + 5),
            read_f32(src_ptr, base + 6),
            read_f32(src_ptr, base + 7),
        ];
        let color = [
            read_f32(src_ptr, base + 8),
            read_f32(src_ptr, base + 9),
            read_f32(src_ptr, base + 10),
            read_f32(src_ptr, base + 11),
        ];
        write_vertex(dst_ptr.add(i * PACKED_VERTEX_BYTES), pos, uv, normal, color);
    }

    needed as i32
}

#[inline]
fn particle_visible(center: [f32; 3], radius: f32, planes: &[f32], plane_count: usize) -> bool {
    for p in 0..plane_count {
        let base = p * 4;
        let dist = planes[base] * center[0]
            + planes[base + 1] * center[1]
            + planes[base + 2] * center[2]
            + planes[base + 3];
        if dist < -radius {
            return false;
        }
    }
    true
}

/// Frustum-culls and billboard-packs particles into 16-byte vertices.
///
/// Each surviving particle emits four vertices (16 bytes each). At most
/// `max_out_particles` quads are written; `out_particle_count_ptr` receives
/// the number of quads emitted. Returns the number of vertices written
/// (`emitted * 4`) or `-errno`.
///
/// # Safety
/// `particles_ptr` must be valid for `particle_count * 13` f32 reads,
/// `planes_ptr` for `plane_count * 4` f32 reads, `camera_right_ptr` and
/// `camera_up_ptr` for 3 f32 reads each, `out_vertices_ptr` for
/// `out_vertex_capacity` byte writes, and `out_particle_count_ptr` for one
/// `u32` write.
#[no_mangle]
pub unsafe extern "C" fn tungsten_pack_particles(
    particles_ptr: *const f32,
    particle_count: usize,
    planes_ptr: *const f32,
    plane_count: usize,
    camera_right_ptr: *const f32,
    camera_up_ptr: *const f32,
    max_out_particles: usize,
    out_vertices_ptr: *mut u8,
    out_vertex_capacity: usize,
    out_particle_count_ptr: *mut u32,
) -> i32 {
    if out_particle_count_ptr.is_null() {
        return -libc::EINVAL;
    }
    out_particle_count_ptr.write(0);

    if particle_count > i32::MAX as usize || plane_count > i32::MAX as usize {
        return -libc::EOVERFLOW;
    }
    if max_out_particles > (i32::MAX as usize) / (4 * PACKED_VERTEX_BYTES) {
        return -libc::EOVERFLOW;
    }
    let required_capacity = match max_out_particles
        .checked_mul(4)
        .and_then(|v| v.checked_mul(PACKED_VERTEX_BYTES))
    {
        Some(n) => n,
        None => return -libc::EOVERFLOW,
    };
    if particle_count > usize::MAX / PARTICLE_FLOATS
        || plane_count > usize::MAX / 4
        || (particle_count > 0 && particles_ptr.is_null())
        || (plane_count > 0 && planes_ptr.is_null())
        || camera_right_ptr.is_null()
        || camera_up_ptr.is_null()
        || (max_out_particles > 0
            && (out_vertices_ptr.is_null() || out_vertex_capacity < required_capacity))
    {
        return -libc::EINVAL;
    }
    if particle_count == 0 || max_out_particles == 0 {
        return 0;
    }

    let right = [
        camera_right_ptr.read_unaligned(),
        camera_right_ptr.add(1).read_unaligned(),
        camera_right_ptr.add(2).read_unaligned(),
    ];
    let up = [
        camera_up_ptr.read_unaligned(),
        camera_up_ptr.add(1).read_unaligned(),
        camera_up_ptr.add(2).read_unaligned(),
    ];
    // Normal = normalize(cross(right, up)); degenerate camera basis falls back
    // to +Z so the packer never emits NaN normals.
    let mut normal = [
        right[1] * up[2] - right[2] * up[1],
        right[2] * up[0] - right[0] * up[2],
        right[0] * up[1] - right[1] * up[0],
    ];
    let nlen = (normal[0] * normal[0] + normal[1] * normal[1] + normal[2] * normal[2]).sqrt();
    if nlen.is_finite() && nlen > 1e-6 {
        normal[0] /= nlen;
        normal[1] /= nlen;
        normal[2] /= nlen;
    } else {
        normal = [0.0, 0.0, 1.0];
    }

    let planes: &[f32] = if plane_count > 0 {
        std::slice::from_raw_parts(planes_ptr, plane_count * 4)
    } else {
        &[]
    };

    let mut emitted: usize = 0;
    for i in 0..particle_count {
        if emitted >= max_out_particles {
            break;
        }
        let base = i * PARTICLE_FLOATS;
        let center = [
            read_f32(particles_ptr, base),
            read_f32(particles_ptr, base + 1),
            read_f32(particles_ptr, base + 2),
        ];
        let half_w = read_f32(particles_ptr, base + 3);
        let half_h = read_f32(particles_ptr, base + 4);
        if !(center[0].is_finite() && center[1].is_finite() && center[2].is_finite())
            || !half_w.is_finite()
            || !half_h.is_finite()
            || half_w <= 0.0
            || half_h <= 0.0
        {
            continue;
        }
        let radius = (half_w * half_w + half_h * half_h).sqrt();
        if !particle_visible(center, radius, planes, plane_count) {
            continue;
        }

        let u0 = read_f32(particles_ptr, base + 5);
        let v0 = read_f32(particles_ptr, base + 6);
        let u1 = read_f32(particles_ptr, base + 7);
        let v1 = read_f32(particles_ptr, base + 8);
        let color = [
            read_f32(particles_ptr, base + 9),
            read_f32(particles_ptr, base + 10),
            read_f32(particles_ptr, base + 11),
            read_f32(particles_ptr, base + 12),
        ];

        let rx = right[0] * half_w;
        let ry = right[1] * half_w;
        let rz = right[2] * half_w;
        let ux = up[0] * half_h;
        let uy = up[1] * half_h;
        let uz = up[2] * half_h;

        let top_left = [center[0] - rx + ux, center[1] - ry + uy, center[2] - rz + uz];
        let top_right = [center[0] + rx + ux, center[1] + ry + uy, center[2] + rz + uz];
        let bottom_right = [center[0] + rx - ux, center[1] + ry - uy, center[2] + rz - uz];
        let bottom_left = [center[0] - rx - ux, center[1] - ry - uy, center[2] - rz - uz];

        let out_base = out_vertices_ptr.add(emitted * 4 * PACKED_VERTEX_BYTES);
        write_vertex(out_base, top_left, [u0, v0], normal, color);
        write_vertex(
            out_base.add(PACKED_VERTEX_BYTES),
            top_right,
            [u1, v0],
            normal,
            color,
        );
        write_vertex(
            out_base.add(2 * PACKED_VERTEX_BYTES),
            bottom_right,
            [u1, v1],
            normal,
            color,
        );
        write_vertex(
            out_base.add(3 * PACKED_VERTEX_BYTES),
            bottom_left,
            [u0, v1],
            normal,
            color,
        );
        emitted += 1;
    }

    out_particle_count_ptr.write(emitted as u32);
    (emitted * 4 * PACKED_VERTEX_BYTES) as i32
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn packs_vertex_quantization() {
        let vertex = [
            0.0f32, 4.0, -4.0, // positions
            0.5, -0.5, // uv
            0.0, 0.0, 1.0, // normal
            1.0, 0.5, 0.0, 1.0, // rgba
        ];
        let mut out = [0u8; 16];
        let written =
            unsafe { tungsten_pack_vertices_16b(vertex.as_ptr(), 1, out.as_mut_ptr(), out.len()) };
        assert_eq!(written, 16);
        let px = u16::from_le_bytes([out[0], out[1]]);
        let py = u16::from_le_bytes([out[2], out[3]]);
        let pz = u16::from_le_bytes([out[4], out[5]]);
        assert_eq!(px, 32768);
        assert_eq!(py, 49151);
        assert_eq!(pz, 16384);
        // +Z normal encodes near (0,0) in oct space.
        assert_eq!(out[6] as i8, 0);
        assert_eq!(out[7] as i8, 0);
        // uv 0.5 and -0.5 with UV_RANGE 16.
        let qu = i16::from_le_bytes([out[8], out[9]]);
        let qv = i16::from_le_bytes([out[10], out[11]]);
        assert_eq!(qu, 1024);
        assert_eq!(qv, -1024);
        assert_eq!(&out[12..16], &[255, 128, 0, 255]);
    }

    #[test]
    fn pack_vertices_rejects_bad_buffers() {
        let v = [0.0f32; 12];
        let mut out = [0u8; 16];
        unsafe {
            assert_eq!(
                tungsten_pack_vertices_16b(v.as_ptr(), 1, out.as_mut_ptr(), 15),
                -libc::EINVAL
            );
            assert_eq!(
                tungsten_pack_vertices_16b(std::ptr::null(), 1, out.as_mut_ptr(), 16),
                -libc::EINVAL
            );
            assert_eq!(
                tungsten_pack_vertices_16b(v.as_ptr(), 0, std::ptr::null_mut(), 0),
                0
            );
        }
    }

    #[test]
    fn culls_and_packs_particles() {
        // Frustum looking toward +Z: z >= 0 and z <= 10, |x|,|y| <= 5.
        let planes = [
            1.0f32, 0.0, 0.0, 5.0, -1.0, 0.0, 0.0, 5.0, 0.0, 1.0, 0.0, 5.0, 0.0, -1.0, 0.0, 5.0,
            0.0, 0.0, 1.0, 0.5, 0.0, 0.0, -1.0, 10.0,
        ];
        // Particle 0 visible at (0,0,2), particle 1 behind camera at z=-5.
        let particles = [
            0.0f32, 0.0, 2.0, 0.5, 1.0, 0.0, 0.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0,
            0.0f32, 0.0, -5.0, 0.5, 1.0, 0.0, 0.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0,
        ];
        let right = [1.0f32, 0.0, 0.0];
        let up = [0.0f32, 1.0, 0.0];
        let mut out = vec![0u8; 2 * 4 * 16];
        let mut emitted = 0u32;
        let written = unsafe {
            tungsten_pack_particles(
                particles.as_ptr(),
                2,
                planes.as_ptr(),
                6,
                right.as_ptr(),
                up.as_ptr(),
                2,
                out.as_mut_ptr(),
                out.len(),
                &mut emitted,
            )
        };
        assert_eq!(emitted, 1);
        assert_eq!(written, 4 * 16);
        // Normal should be cross(right, up) = +Z -> oct (0,0).
        assert_eq!(out[6] as i8, 0);
        assert_eq!(out[7] as i8, 0);

        // Capacity check and cap enforcement.
        let mut emitted2 = 0u32;
        let written2 = unsafe {
            tungsten_pack_particles(
                particles.as_ptr(),
                2,
                planes.as_ptr(),
                6,
                right.as_ptr(),
                up.as_ptr(),
                2,
                out.as_mut_ptr(),
                16,
                &mut emitted2,
            )
        };
        assert_eq!(written2, -libc::EINVAL);
        assert_eq!(emitted2, 0);

        let mut emitted3 = 0u32;
        let written3 = unsafe {
            tungsten_pack_particles(
                particles.as_ptr(),
                2,
                planes.as_ptr(),
                6,
                right.as_ptr(),
                up.as_ptr(),
                1,
                out.as_mut_ptr(),
                out.len(),
                &mut emitted3,
            )
        };
        assert_eq!(emitted3, 1);
        assert_eq!(written3, 64);
    }
}
