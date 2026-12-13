use crate::schema::{ColorizeSpec, RegionKind};
use resvg::tiny_skia::{IntSize, Pixmap};
use serde::Serialize;
use std::collections::VecDeque;
use std::fs::File;
use std::io::{BufReader, BufWriter};
use std::path::Path;

#[derive(Debug, Clone, Serialize)]
pub struct LineartRegionInfo {
    pub id: usize,
    pub area_px: usize,
    pub seed_x: u32,
    pub seed_y: u32,
    pub bbox: [u32; 4],
    pub touches_top_or_side_border: bool,
}

#[derive(Debug, Clone, Serialize)]
pub struct LineartAnalysis {
    pub width: u32,
    pub height: u32,
    pub regions: Vec<LineartRegionInfo>,
}

/// Parse `#RRGGBB` or `RRGGBB` into `[r, g, b]`. Falls back to slate `[15, 23, 42]`.
pub fn parse_hex_rgb(hex: &str) -> [u8; 3] {
    let clean = hex.trim().trim_start_matches('#');
    if clean.len() == 6 {
        if let (Ok(r), Ok(g), Ok(b)) = (
            u8::from_str_radix(&clean[0..2], 16),
            u8::from_str_radix(&clean[2..4], 16),
            u8::from_str_radix(&clean[4..6], 16),
        ) {
            return [r, g, b];
        }
    }
    [15, 23, 42]
}

/// Decode a `.png`, `.webp`, or `.jpg`/`.jpeg` image into straight RGBA8 bytes.
pub fn load_raster_rgba(path: &Path) -> Result<(u32, u32, Vec<u8>), String> {
    let ext = path
        .extension()
        .and_then(|s| s.to_str())
        .map(|s| s.to_ascii_lowercase())
        .unwrap_or_default();

    match ext.as_str() {
        "jpg" | "jpeg" => {
            let bytes = std::fs::read(path).map_err(|e| format!("read {}: {e}", path.display()))?;
            let mut dec = zune_jpeg::JpegDecoder::new(&bytes);
            let pixels = dec
                .decode()
                .map_err(|e| format!("decode jpeg {}: {e:?}", path.display()))?;
            let info = dec
                .info()
                .ok_or_else(|| format!("missing jpeg info: {}", path.display()))?;
            let w = info.width as u32;
            let h = info.height as u32;
            let total = (w as usize) * (h as usize);
            let rgba = if total > 0 && pixels.len() == total * 3 {
                rgb_to_rgba(&pixels)
            } else if total > 0 && pixels.len() == total * 4 {
                pixels
            } else if pixels.len() == total {
                gray_to_rgba(&pixels)
            } else {
                return Err(format!(
                    "unsupported jpeg pixel layout ({} bytes for {}x{}): {}",
                    pixels.len(),
                    w,
                    h,
                    path.display()
                ));
            };
            Ok((w, h, rgba))
        }
        "webp" => {
            let file = File::open(path).map_err(|e| format!("open {}: {e}", path.display()))?;
            let reader = BufReader::new(file);
            let mut dec = image_webp::WebPDecoder::new(reader)
                .map_err(|e| format!("webp header {}: {e:?}", path.display()))?;
            let (w, h) = dec.dimensions();
            let has_alpha = dec.has_alpha();
            let buf_len = dec
                .output_buffer_size()
                .ok_or_else(|| format!("webp too large: {}", path.display()))?;
            let mut raw = vec![0u8; buf_len];
            dec.read_image(&mut raw)
                .map_err(|e| format!("decode webp {}: {e:?}", path.display()))?;
            let rgba = if has_alpha {
                raw
            } else {
                rgb_to_rgba(&raw)
            };
            Ok((w, h, rgba))
        }
        _ => {
            let file = File::open(path).map_err(|e| format!("open {}: {e}", path.display()))?;
            let reader = BufReader::new(file);
            let mut dec = png::Decoder::new(reader);
            dec.set_transformations(
                png::Transformations::EXPAND | png::Transformations::STRIP_16,
            );
            let mut reader = dec
                .read_info()
                .map_err(|e| format!("png header {}: {e}", path.display()))?;
            let mut raw = vec![0u8; reader.output_buffer_size()];
            let info = reader
                .next_frame(&mut raw)
                .map_err(|e| format!("decode png {}: {e}", path.display()))?;
            let bytes = &raw[..info.buffer_size()];
            let rgba = match info.color_type {
                png::ColorType::Rgba => bytes.to_vec(),
                png::ColorType::Rgb => rgb_to_rgba(bytes),
                png::ColorType::GrayscaleAlpha => gray_alpha_to_rgba(bytes),
                png::ColorType::Grayscale => gray_to_rgba(bytes),
                png::ColorType::Indexed => {
                    return Err(format!("unexpected indexed png after EXPAND: {}", path.display()));
                }
            };
            Ok((info.width, info.height, rgba))
        }
    }
}

/// Decode a raster `.png` or `.webp` image directly into a premultiplied `tiny_skia::Pixmap`.
pub fn load_raster_pixmap(path: &Path) -> Result<Pixmap, String> {
    let (w, h, mut rgba) = load_raster_rgba(path)?;
    for px in rgba.chunks_exact_mut(4) {
        let a = px[3] as u16;
        px[0] = ((px[0] as u16 * a + 127) / 255) as u8;
        px[1] = ((px[1] as u16 * a + 127) / 255) as u8;
        px[2] = ((px[2] as u16 * a + 127) / 255) as u8;
    }
    let size = IntSize::from_wh(w.max(1), h.max(1))
        .ok_or_else(|| format!("invalid image dimensions {w}x{h}"))?;
    Pixmap::from_vec(rgba, size).ok_or_else(|| format!("create pixmap for {}", path.display()))
}

/// Save straight RGBA8 pixel bytes to a `.png` file.
pub fn save_png_rgba(path: &Path, width: u32, height: u32, rgba: &[u8]) -> Result<(), String> {
    if let Some(parent) = path.parent() {
        if !parent.as_os_str().is_empty() {
            std::fs::create_dir_all(parent).map_err(|e| format!("mkdir: {e}"))?;
        }
    }
    let file = File::create(path).map_err(|e| format!("create {}: {e}", path.display()))?;
    let w = BufWriter::new(file);
    let mut enc = png::Encoder::new(w, width, height);
    enc.set_color(png::ColorType::Rgba);
    enc.set_depth(png::BitDepth::Eight);
    let mut writer = enc.write_header().map_err(|e| format!("png header: {e}"))?;
    writer
        .write_image_data(rgba)
        .map_err(|e| format!("write png data: {e}"))
}

fn build_ink_and_barrier(
    src: &[u8],
    uw: usize,
    uh: usize,
    line_threshold: u8,
    gap_close_px: u8,
) -> (Vec<u8>, Vec<[u8; 3]>, Vec<bool>) {
    let total = uw * uh;
    let mut ink_alpha = vec![0u8; total];
    let mut ink_rgb = vec![[20u8, 16u8, 28u8]; total];
    for (i, px) in src.chunks_exact(4).enumerate() {
        let luma = 0.299 * px[0] as f32 + 0.587 * px[1] as f32 + 0.114 * px[2] as f32;
        let darkness = if luma >= 235.0 {
            0.0
        } else {
            (255.0 - luma).clamp(0.0, 255.0)
        };
        let alpha_factor = px[3] as f32 / 255.0;
        let matte = (darkness * alpha_factor).round().clamp(0.0, 255.0) as u8;
        ink_alpha[i] = matte;
        ink_rgb[i] = [px[0], px[1], px[2]];
    }

    let thresh = line_threshold.max(12);
    let mut barrier: Vec<bool> = ink_alpha.iter().map(|&a| a >= thresh).collect();
    if gap_close_px > 0 {
        barrier = close_barrier_gaps(&barrier, uw, uh, gap_close_px.min(2));
    }
    (ink_alpha, ink_rgb, barrier)
}

/// Analyze enclosed regions in B&W lineart so an AI agent or UI knows exact `(seed_x, seed_y)` points.
pub fn analyze_lineart_regions(
    lineart_path: &Path,
    line_threshold: u8,
    gap_close_px: u8,
    min_area: usize,
) -> Result<LineartAnalysis, String> {
    let (w, h, src) = load_raster_rgba(lineart_path)?;
    let uw = w as usize;
    let uh = h as usize;
    let total = uw * uh;
    let (_ink_a, _ink_rgb, barrier) =
        build_ink_and_barrier(&src, uw, uh, line_threshold, gap_close_px);

    let mut visited = vec![false; total];
    let mut queue = VecDeque::new();
    let mut regions = Vec::new();
    let mut pixels = Vec::new();

    for start in 0..total {
        if barrier[start] || visited[start] {
            continue;
        }
        visited[start] = true;
        queue.push_back(start);
        pixels.clear();
        let mut min_x = uw;
        let mut min_y = uh;
        let mut max_x = 0usize;
        let mut max_y = 0usize;
        let mut sum_x = 0usize;
        let mut sum_y = 0usize;
        let mut touches_border = false;

        while let Some(idx) = queue.pop_front() {
            let x = idx % uw;
            let y = idx / uw;
            pixels.push((x, y));
            min_x = min_x.min(x);
            min_y = min_y.min(y);
            max_x = max_x.max(x);
            max_y = max_y.max(y);
            sum_x += x;
            sum_y += y;
            if x == 0 || x + 1 == uw || y == 0 {
                touches_border = true;
            }
            let neighbors = [
                x.checked_sub(1).map(|nx| y * uw + nx),
                (x + 1 < uw).then(|| y * uw + x + 1),
                y.checked_sub(1).map(|ny| ny * uw + x),
                (y + 1 < uh).then(|| (y + 1) * uw + x),
            ];
            for nb in neighbors.into_iter().flatten() {
                if !barrier[nb] && !visited[nb] {
                    visited[nb] = true;
                    queue.push_back(nb);
                }
            }
        }

        let area = pixels.len();
        if area < min_area {
            continue;
        }
        let cx = (sum_x / area) as isize;
        let cy = (sum_y / area) as isize;
        let &(sx, sy) = pixels
            .iter()
            .min_by_key(|&&(px, py)| {
                let dx = px as isize - cx;
                let dy = py as isize - cy;
                dx * dx + dy * dy
            })
            .unwrap();

        regions.push(LineartRegionInfo {
            id: 0,
            area_px: area,
            seed_x: sx as u32,
            seed_y: sy as u32,
            bbox: [min_x as u32, min_y as u32, max_x as u32, max_y as u32],
            touches_top_or_side_border: touches_border,
        });
    }

    regions.sort_by(|a, b| b.area_px.cmp(&a.area_px));
    for (idx, reg) in regions.iter_mut().enumerate() {
        reg.id = idx;
    }

    Ok(LineartAnalysis {
        width: w,
        height: h,
        regions,
    })
}

/// PaintMan-style offline AI lineart colorizer & 2-tone Japanese cel-shader.
///
/// Takes dark/transparent-bg anime lineart PNG/WebP/JPG + seed points/palette (`ColorizeSpec`)
/// and outputs clean cel-shaded RGBA8 artwork with ink composited on top.
pub fn colorize_lineart(
    lineart_path: &Path,
    spec: &ColorizeSpec,
) -> Result<(u32, u32, Vec<u8>), String> {
    let (w, h, src) = load_raster_rgba(lineart_path)?;
    let uw = w as usize;
    let uh = h as usize;
    let total = uw * uh;

    // 1. Extract ink darkness matte [0..255] + barrier mask
    let (ink_alpha, ink_rgb, barrier) =
        build_ink_and_barrier(&src, uw, uh, spec.line_threshold, spec.gap_close_px);

    // 2. Flood-fill seeded regions inside closed line contours
    let mut region_map = vec![-1i32; total];
    let mut queue = VecDeque::new();
    for (seed_idx, seed) in spec.seeds.iter().enumerate() {
        let Some(start) = find_seed_pixel(seed.x, seed.y, uw, uh, &barrier, &region_map) else {
            continue;
        };
        region_map[start] = seed_idx as i32;
        queue.push_back(start);
        while let Some(idx) = queue.pop_front() {
            let x = idx % uw;
            let y = idx / uw;
            let neighbors = [
                x.checked_sub(1).map(|nx| y * uw + nx),
                (x + 1 < uw).then(|| y * uw + x + 1),
                y.checked_sub(1).map(|ny| ny * uw + x),
                (y + 1 < uh).then(|| (y + 1) * uw + x),
            ];
            for nb in neighbors.into_iter().flatten() {
                if !barrier[nb] && region_map[nb] == -1 {
                    region_map[nb] = seed_idx as i32;
                    queue.push_back(nb);
                }
            }
        }
    }

    // 3. Dilate filled region IDs under anti-aliased ink pixels to prevent white fringes
    let passes = spec.underfill_px.min(3);
    for _ in 0..passes {
        let prev = region_map.clone();
        for y in 0..uh {
            for x in 0..uw {
                let idx = y * uw + x;
                if prev[idx] != -1 {
                    continue;
                }
                let pick = [
                    x.checked_sub(1).map(|nx| prev[y * uw + nx]).unwrap_or(-1),
                    (x + 1 < uw).then(|| prev[y * uw + x + 1]).unwrap_or(-1),
                    y.checked_sub(1).map(|ny| prev[ny * uw + x]).unwrap_or(-1),
                    (y + 1 < uh).then(|| prev[(y + 1) * uw + x]).unwrap_or(-1),
                ]
                .into_iter()
                .find(|&id| id >= 0);
                if let Some(id) = pick {
                    region_map[idx] = id;
                }
            }
        }
    }

    // 3b. Auto-heal tiny unseeded enclosed pinholes (<= 140px) between hair strands & folds
    heal_interior_pinholes(&mut region_map, &barrier, uw, uh, 140);

    // Precompute bounding boxes + colors per seed region
    let n_seeds = spec.seeds.len();
    let mut bounds = vec![[uw, uh, 0usize, 0usize]; n_seeds];
    for y in 0..uh {
        for x in 0..uw {
            let r = region_map[y * uw + x];
            if r >= 0 {
                let b = &mut bounds[r as usize];
                b[0] = b[0].min(x);
                b[1] = b[1].min(y);
                b[2] = b[2].max(x);
                b[3] = b[3].max(y);
            }
        }
    }

    let palette: Vec<([u8; 3], [u8; 3])> = spec
        .seeds
        .iter()
        .map(|s| {
            let base = parse_hex_rgb(&s.hex);
            let shadow = s
                .shadow_hex
                .as_deref()
                .map(parse_hex_rgb)
                .unwrap_or_else(|| derive_anime_cel_shadow(base, s.kind));
            (base, shadow)
        })
        .collect();
    let blush_rgb = spec.blush_hex.as_deref().map(parse_hex_rgb);

    // Light direction unit vector (pixel coordinates: +Y is down)
    let rad = spec.light_angle_deg.to_radians();
    let lx = rad.cos();
    let ly = rad.sin();
    let shadow_d1 = (w.max(h) as f32 * 0.009).clamp(5.0, 14.0);
    let shadow_d2 = (w.max(h) as f32 * 0.020).clamp(11.0, 28.0);

    // 4. Shade pixels (flat color + 2-tone cel shadow + hair shine + eye gloss + cheek blush)
    let mut out = vec![0u8; total * 4];
    for y in 0..uh {
        for x in 0..uw {
            let idx = y * uw + x;
            let r = region_map[idx];
            let ink_a = ink_alpha[idx] as f32 / 255.0;

            let mut col_rgb = if r >= 0 {
                let r_u = r as usize;
                let seed = &spec.seeds[r_u];
                let (base, shadow) = palette[r_u];

                let [bx0, by0, bx1, by1] = bounds[r_u];
                let bw = (bx1.saturating_sub(bx0)).max(1) as f32;
                let bh = (by1.saturating_sub(by0)).max(1) as f32;
                let u = (x - bx0) as f32 / bw;
                let v = (y - by0) as f32 / bh;

                // Directional anime cel shadow:
                // 1) Cast shadow from an upstream solid region toward the light (bangs over skin, chin over neck)
                // 2) Form shadow along the turned bottom-right edge away from light
                let in_shadow = if seed.kind == RegionKind::Background || seed.kind == RegionKind::Eye {
                    false
                } else {
                    let ux1 = (x as f32 - lx * shadow_d1).round() as isize;
                    let uy1 = (y as f32 - ly * shadow_d1).round() as isize;
                    let ux2 = (x as f32 - lx * shadow_d2).round() as isize;
                    let uy2 = (y as f32 - ly * shadow_d2).round() as isize;
                    let cast_shadow = is_solid_other_region(&region_map, uw, uh, ux1, uy1, r)
                        && is_solid_other_region(&region_map, uw, uh, ux2, uy2, r);

                    let fx1 = (x as f32 + lx * (shadow_d1 * 0.9)).round() as isize;
                    let fy1 = (y as f32 + ly * (shadow_d1 * 0.9)).round() as isize;
                    let form_shadow =
                        is_exterior_or_unseeded(&region_map, uw, uh, fx1, fy1) && (u * lx + v * ly > 0.78);

                    cast_shadow || form_shadow
                };

                let mut c = if in_shadow {
                    [shadow[0] as f32, shadow[1] as f32, shadow[2] as f32]
                } else {
                    [base[0] as f32, base[1] as f32, base[2] as f32]
                };

                // Crisp broken anime cel hair highlight ribbon on primary hair crown
                if seed.kind == RegionKind::Hair
                    && spec.add_hair_highlight
                    && !in_shadow
                    && bw > 160.0
                    && bh > 120.0
                {
                    let arch_y = 0.25 + 0.08 * ((u - 0.5) * 2.0).powi(2);
                    let dist = (v - arch_y).abs();
                    let strand_gap = (u * 38.0 + v * 9.0).sin();
                    if dist < 0.022 && (u - 0.5).abs() < 0.34 && strand_gap > -0.15 {
                        let shine = if dist < 0.011 { 0.34 } else { 0.18 };
                        c[0] += (255.0 - c[0]) * shine;
                        c[1] += (255.0 - c[1]) * shine;
                        c[2] += (255.0 - c[2]) * shine;
                    }
                }

                // Anime iris vertical gradient + lower glow (skip for near-white sclera)
                if seed.kind == RegionKind::Eye && (base[0] < 220 || base[1] < 220 || base[2] < 220) {
                    if v < 0.42 {
                        let shade = 0.62 + 0.38 * (v / 0.42);
                        c[0] *= shade;
                        c[1] *= shade;
                        c[2] = (c[2] * (shade + 0.08)).min(255.0);
                    } else if v > 0.58 {
                        let glow = ((v - 0.58) / 0.42) * 0.45 * (1.0 - (u - 0.5).abs() * 1.4).max(0.0);
                        c[0] += (255.0 - c[0]) * glow;
                        c[1] += (255.0 - c[1]) * glow;
                        c[2] += (255.0 - c[2]) * glow;
                    }
                    let d_spec = ((u - 0.32).powi(2) + (v - 0.28).powi(2)).sqrt();
                    if d_spec < 0.14 {
                        c = [255.0, 255.0, 255.0];
                    }
                }

                // Subtle anime skin blush on primary face region only
                if seed.kind == RegionKind::Skin && bw > 140.0 && bh > 140.0 {
                    if let Some(blush) = blush_rgb {
                        let d_left = ((u - 0.28).powi(2) * 2.4 + (v - 0.63).powi(2) * 6.0).sqrt();
                        let d_right = ((u - 0.72).powi(2) * 2.4 + (v - 0.63).powi(2) * 6.0).sqrt();
                        let glow = ((0.16 - d_left).max(0.0).max((0.16 - d_right).max(0.0)) / 0.16) * 0.15;
                        if glow > 0.001 {
                            c[0] += (blush[0] as f32 - c[0]) * glow;
                            c[1] += (blush[1] as f32 - c[1]) * glow;
                            c[2] += (blush[2] as f32 - c[2]) * glow;
                        }
                    }
                }

                Some(c)
            } else if spec.preserve_paper_alpha {
                Some([src[idx * 4] as f32, src[idx * 4 + 1] as f32, src[idx * 4 + 2] as f32])
            } else {
                None
            };

            let out_px = &mut out[idx * 4..idx * 4 + 4];
            match (&mut col_rgb, ink_a > 0.02) {
                (Some(c), _) => {
                    // Composite crisp G-pen ink over filled region
                    let ir = ink_rgb[idx][0] as f32;
                    let ig = ink_rgb[idx][1] as f32;
                    let ib = ink_rgb[idx][2] as f32;
                    out_px[0] = (c[0] * (1.0 - ink_a) + ir * ink_a).round().clamp(0.0, 255.0) as u8;
                    out_px[1] = (c[1] * (1.0 - ink_a) + ig * ink_a).round().clamp(0.0, 255.0) as u8;
                    out_px[2] = (c[2] * (1.0 - ink_a) + ib * ink_a).round().clamp(0.0, 255.0) as u8;
                    out_px[3] = 255;
                }
                (None, true) => {
                    out_px[0] = ink_rgb[idx][0];
                    out_px[1] = ink_rgb[idx][1];
                    out_px[2] = ink_rgb[idx][2];
                    out_px[3] = ink_alpha[idx];
                }
                (None, false) => {
                    out_px[0] = 0;
                    out_px[1] = 0;
                    out_px[2] = 0;
                    out_px[3] = 0;
                }
            }
        }
    }

    Ok((w, h, out))
}

fn is_exterior_or_unseeded(map: &[i32], w: usize, h: usize, x: isize, y: isize) -> bool {
    if x < 0 || y < 0 || x as usize >= w || y as usize >= h {
        return true;
    }
    map[y as usize * w + x as usize] < 0
}

fn is_solid_other_region(map: &[i32], w: usize, h: usize, x: isize, y: isize, r: i32) -> bool {
    if x < 0 || y < 0 || x as usize >= w || y as usize >= h {
        return false;
    }
    let nr = map[y as usize * w + x as usize];
    nr >= 0 && nr != r
}

/// Absorb small unseeded interior pockets (between hair strands/folds) from neighboring colored region.
fn heal_interior_pinholes(
    region_map: &mut [i32],
    barrier: &[bool],
    w: usize,
    h: usize,
    max_area: usize,
) {
    let total = w * h;
    let mut visited = vec![false; total];
    let mut queue = VecDeque::new();
    let mut component = Vec::new();

    for start in 0..total {
        if region_map[start] != -1 || barrier[start] || visited[start] {
            continue;
        }
        visited[start] = true;
        queue.push_back(start);
        component.clear();
        let mut touches_edge = false;
        let mut neighbor_region = -1i32;

        while let Some(idx) = queue.pop_front() {
            let x = idx % w;
            let y = idx / w;
            component.push(idx);
            if x == 0 || x + 1 == w || y == 0 || y + 1 == h {
                touches_edge = true;
            }
            let neighbors = [
                x.checked_sub(1).map(|nx| y * w + nx),
                (x + 1 < w).then(|| y * w + x + 1),
                y.checked_sub(1).map(|ny| ny * w + x),
                (y + 1 < h).then(|| (y + 1) * w + x),
            ];
            for nb in neighbors.into_iter().flatten() {
                if region_map[nb] >= 0 && neighbor_region == -1 {
                    neighbor_region = region_map[nb];
                } else if !barrier[nb] && region_map[nb] == -1 && !visited[nb] {
                    visited[nb] = true;
                    queue.push_back(nb);
                }
            }
        }

        if !touches_edge && component.len() <= max_area && neighbor_region >= 0 {
            for idx in &component {
                region_map[*idx] = neighbor_region;
            }
        }
    }
}

/// Derive a cool/violet-tinted anime cel shadow rather than muddy grey/black.
fn derive_anime_cel_shadow(base: [u8; 3], kind: RegionKind) -> [u8; 3] {
    let (mul_r, mul_g, mul_b) = match kind {
        RegionKind::Skin => (0.90, 0.77, 0.78),
        RegionKind::Hair => (0.72, 0.70, 0.85),
        _ => (0.74, 0.74, 0.86),
    };
    [
        (base[0] as f32 * mul_r).round().clamp(0.0, 255.0) as u8,
        (base[1] as f32 * mul_g).round().clamp(0.0, 255.0) as u8,
        (base[2] as f32 * mul_b).round().clamp(0.0, 255.0) as u8,
    ]
}

fn find_seed_pixel(
    sx: u32,
    sy: u32,
    w: usize,
    h: usize,
    barrier: &[bool],
    region_map: &[i32],
) -> Option<usize> {
    if w == 0 || h == 0 {
        return None;
    }
    let cx = (sx as isize).clamp(0, w as isize - 1);
    let cy = (sy as isize).clamp(0, h as isize - 1);
    for radius in 0..=4isize {
        for dy in -radius..=radius {
            for dx in -radius..=radius {
                let nx = cx + dx;
                let ny = cy + dy;
                if nx >= 0 && ny >= 0 && (nx as usize) < w && (ny as usize) < h {
                    let idx = ny as usize * w + nx as usize;
                    if !barrier[idx] && region_map[idx] == -1 {
                        return Some(idx);
                    }
                }
            }
        }
    }
    None
}

/// Morphological dilation followed by erosion on barrier mask to close tiny ink corner gaps.
fn close_barrier_gaps(mask: &[bool], w: usize, h: usize, radius: u8) -> Vec<bool> {
    let r = radius as isize;
    let mut dilated = vec![false; mask.len()];
    for y in 0..h {
        for x in 0..w {
            let mut hit = false;
            'outer: for dy in -r..=r {
                for dx in -r..=r {
                    let nx = x as isize + dx;
                    let ny = y as isize + dy;
                    if nx >= 0 && ny >= 0 && (nx as usize) < w && (ny as usize) < h {
                        if mask[ny as usize * w + nx as usize] {
                            hit = true;
                            break 'outer;
                        }
                    }
                }
            }
            dilated[y * w + x] = hit;
        }
    }
    let mut closed = vec![false; mask.len()];
    for y in 0..h {
        for x in 0..w {
            let idx = y * w + x;
            if mask[idx] {
                closed[idx] = true;
                continue;
            }
            let mut all_hit = true;
            'erode: for dy in -r..=r {
                for dx in -r..=r {
                    let nx = x as isize + dx;
                    let ny = y as isize + dy;
                    if nx < 0
                        || ny < 0
                        || (nx as usize) >= w
                        || (ny as usize) >= h
                        || !dilated[ny as usize * w + nx as usize]
                    {
                        all_hit = false;
                        break 'erode;
                    }
                }
            }
            closed[idx] = all_hit;
        }
    }
    closed
}

fn rgb_to_rgba(rgb: &[u8]) -> Vec<u8> {
    let mut out = Vec::with_capacity((rgb.len() / 3) * 4);
    for px in rgb.chunks_exact(3) {
        out.extend_from_slice(&[px[0], px[1], px[2], 255]);
    }
    out
}

fn gray_to_rgba(gray: &[u8]) -> Vec<u8> {
    let mut out = Vec::with_capacity(gray.len() * 4);
    for &g in gray {
        out.extend_from_slice(&[g, g, g, 255]);
    }
    out
}

fn gray_alpha_to_rgba(ga: &[u8]) -> Vec<u8> {
    let mut out = Vec::with_capacity(ga.len() * 2);
    for px in ga.chunks_exact(2) {
        out.extend_from_slice(&[px[0], px[0], px[0], px[1]]);
    }
    out
}
