// AuroraAOSP boot animation - aurora + ridge + wordmark reveal
// Aurora raymarch core based on "Auroras" by nimitz (2017)
//   https://www.shadertoy.com/view/XtGGRt
//   licensed CC BY-NC-SA 3.0 - non-commercial, attribution, share-alike.
// Ridge, wordmark mask, wipe and grade are original AuroraAOSP work.
precision highp float;

uniform vec2  uRes;
uniform float uPhase;     // loop phase 0..1 (periodic)
uniform float uIntro;     // 0..1 first light
uniform float uDescend;   // 0..1 aurora falls down the sky
uniform float uMountain;  // 0..1 ridge reveal
uniform float uWipe;      // -0.4..1.4 wordmark wipe front
uniform float uText;      // 0..1 wordmark presence
uniform sampler2D uMask;  // rgb = baked gradient, a = sharp glyph
uniform sampler2D uGlow;  // a = blurred glyph
uniform float uDebug;

const float PI = 3.14159265359;
const float TAU = 6.28318530718;

mat2 mm2(float a){ float c = cos(a), s = sin(a); return mat2(c, s, -s, c); }

float hash21(vec2 p){
  p = fract(p * vec2(123.34, 456.21));
  p += dot(p, p + 45.32);
  return fract(p.x * p.y);
}

float hash31(vec3 p){
  p = fract(p * 0.1031);
  p += dot(p, p.yzx + 33.33);
  return fract((p.x + p.y) * p.z);
}

float vnoise(vec2 p){
  vec2 i = floor(p), f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  float a = hash21(i);
  float b = hash21(i + vec2(1.0, 0.0));
  float c = hash21(i + vec2(0.0, 1.0));
  float d = hash21(i + vec2(1.0, 1.0));
  return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p){
  float s = 0.0, a = 0.5;
  for (int i = 0; i < 5; i++) {
    s += a * vnoise(p);
    p = p * 2.03 + vec2(17.3, 9.1);
    a *= 0.5;
  }
  return s;
}

// ---- nimitz aurora core -------------------------------------------------
float tri(float x){ return clamp(abs(fract(x) - 0.5), 0.01, 0.49); }
vec2  tri2(vec2 p){ return vec2(tri(p.x) + tri(p.y), tri(p.y + tri(p.x))); }

float triNoise2d(vec2 p, float spd){
  // periodic drift: returns to the exact same field at phase 0 and 1
  float drift = 0.62 * sin(TAU * uPhase) + 0.28 * sin(2.0 * TAU * uPhase + 1.7);
  float z = 1.8, z2 = 2.5, rz = 0.0;
  p *= mm2(p.x * 0.06);
  vec2 bp = p;
  for (float i = 0.0; i < 5.0; i++) {
    vec2 dg = tri2(bp * 1.85) * 0.75;
    dg *= mm2(spd * drift);
    p -= dg / z2;
    bp *= 1.3;
    z2 *= 0.45;
    z *= 0.42;
    p *= 1.21 + (rz - 1.0) * 0.02;
    rz += tri(p.x + tri(p.y)) * z;
    p *= -mm2(2.39996);
  }
  return clamp(1.0 / pow(rz * 29.0, 1.3), 0.0, 0.55);
}

vec4 auroraCore(vec3 ro, vec3 rd, vec2 fc, vec2 off, vec2 scl, float hueOff){
  // slow lateral drift, periodic so the loop is seamless
  vec2 drift = vec2(0.20 * sin(TAU * uPhase), 0.14 * sin(TAU * uPhase + 2.1));
  float hue = 0.55 * sin(TAU * uPhase + 0.6);

  vec4 col = vec4(0.0), avg = vec4(0.0);
  for (float i = 0.0; i < 50.0; i++) {
    float of = 0.006 * hash21(fc) * smoothstep(0.0, 15.0, i);
    float pt = ((0.8 + pow(i, 1.4) * 0.002) - ro.y) / (rd.y * 2.0 + 0.4);
    pt -= of;
    vec3 bpos = ro + pt * rd;
    vec2 p = bpos.zx * scl + off + drift;
    float rzt = triNoise2d(p, 0.06);
    vec3 cv = sin(1.0 - vec3(2.15, -0.5, 1.2) + i * 0.043 + hue + hueOff) * 0.5 + 0.5;
    cv = mix(vec3(dot(cv, vec3(0.33))), cv, 1.30);
    vec4 c2 = vec4(cv * rzt, rzt);
    avg = mix(avg, c2, 0.5);
    col += avg * exp2(-i * 0.065 - 2.5) * smoothstep(0.0, 5.0, i);
  }
  col *= clamp(rd.y * 15.0 + 0.4, 0.0, 1.0);
  return col;
}

// ---- ridge --------------------------------------------------------------
float ridgeH(float x, float seed){
  float n1 = fbm(vec2(x * 2.2 + seed, 3.1));
  float n2 = fbm(vec2(x * 5.6 + seed * 2.0, 8.4));
  float r1 = 1.0 - abs(2.0 * n1 - 1.0);
  float r2 = 1.0 - abs(2.0 * n2 - 1.0);
  float h = 0.130 * r1 + 0.055 * r2;
  h += 0.105 * exp(-pow((x - 0.27) / 0.105, 2.0));
  h += 0.055 * exp(-pow((x - 0.74) / 0.080, 2.0));
  return 0.022 + h;
}

vec3 palette(float t){
  vec3 c = mix(vec3(0.16, 1.00, 0.46), vec3(0.22, 0.88, 1.00), smoothstep(0.00, 0.50, t));
  c = mix(c, vec3(0.72, 0.34, 1.00), smoothstep(0.48, 1.00, t));
  return c;
}

vec3 starField(vec3 rd){
  vec3 c = vec3(0.0);
  for (int i = 0; i < 3; i++) {
    float s = 42.0 + 26.0 * float(i);
    vec3 p = rd * s;
    vec3 id = floor(p);
    vec3 f = fract(p) - 0.5;
    float h = hash31(id);
    float star = smoothstep(0.32, 0.0, length(f)) * step(0.985, h);
    float tw = 0.55 + 0.45 * sin(TAU * 3.0 * uPhase + h * 41.0 + float(i));
    c += star * tw * (0.9 - 0.2 * float(i));
  }
  return c * 0.55;
}

void main(){
  vec2 uv = gl_FragCoord.xy / uRes;
  float aspect = uRes.x / uRes.y;

  // camera: portrait, looking slightly up
  vec2 q = (uv - 0.5) * vec2(aspect, 1.0);
  vec3 ro = vec3(0.0, 0.0, -6.7);
  vec3 rd = normalize(vec3(q.x * 1.7, q.y * 1.7 + 0.42, 1.0));

  // sky
  vec3 sky = mix(vec3(0.004, 0.007, 0.016), vec3(0.016, 0.030, 0.058), pow(clamp(uv.y, 0.0, 1.0), 1.4));
  sky += vec3(0.02, 0.05, 0.06) * exp(-abs(uv.y - 0.24) * 9.0) * 0.6;

  vec3 col = sky + starField(rd) * smoothstep(0.1, 0.4, uIntro);

  // aurora: two layers so the curtains fill the whole sky
  vec4 aur = auroraCore(ro, rd, gl_FragCoord.xy, vec2(0.0), vec2(1.0), 0.0);
  aur += auroraCore(ro, rd, gl_FragCoord.xy, vec2(5.3, -3.7), vec2(1.35), 1.1) * 0.62;
  aur += auroraCore(ro, rd, gl_FragCoord.xy, vec2(-4.1, 2.9), vec2(0.80), 2.3) * 0.50;
  float low = mix(1.05, 0.0, uDescend);
  float vmask = smoothstep(low, low + 0.30, uv.y);
  float front = exp(-abs(uv.y - low) * 7.0) * (1.0 - uDescend)
              * (0.45 + 0.55 * fbm(vec2(uv.x * 5.0, uv.y * 2.5 + uPhase * 2.0)))
              * (0.55 + 0.75 * fbm(vec2(uv.x * 12.0 + 3.0, uv.y * 6.0 - uPhase)));
  vec3 auroraCol = aur.rgb * vec3(0.55, 1.00, 0.72);
  auroraCol = max(auroraCol - 0.020, 0.0) * 2.9;
  vec3 heightTint = mix(vec3(0.40, 1.00, 0.60), vec3(0.62, 0.28, 1.00), smoothstep(0.30, 0.95, uv.y));
  auroraCol *= mix(vec3(1.0), heightTint, 0.60);
  auroraCol *= 1.0 - 0.30 * smoothstep(0.62, 1.0, uv.y);
  col += auroraCol * vmask * uIntro * 1.05;
  col += vec3(0.30, 0.90, 0.62) * front * uIntro * 0.55;

  // ridge silhouettes (far haze, then near black)
  float rFar = ridgeH(uv.x * 0.92 + 0.10, 7.0) * 0.72 + 0.020;
  float rNear = ridgeH(uv.x, 0.0);
  float mFar = smoothstep(rFar + 0.0015, rFar - 0.0015, uv.y);
  float mNear = smoothstep(rNear + 0.0015, rNear - 0.0015, uv.y);

  vec3 farCol = vec3(0.012, 0.020, 0.032)
              + vec3(0.06, 0.18, 0.15) * exp(-abs(uv.y - rFar) * 60.0);
  float nearRim = exp(-max(uv.y - rNear, 0.0) * 130.0) * smoothstep(rNear - 0.002, rNear + 0.004, uv.y);
  vec3 nearCol = vec3(0.0015, 0.0025, 0.0045)
               + vec3(0.22, 0.95, 0.62) * nearRim * 0.75;

  col = mix(col, farCol, mFar * uMountain);
  col = mix(col, nearCol, mNear * uMountain);

  // thin glow hugging the horizon behind the ridge
  col += vec3(0.06, 0.30, 0.22) * exp(-abs(uv.y - rFar) * 14.0) * 0.30 * uMountain;

  // grade the sky before the wordmark so the glyph colours stay saturated
  col = vec3(1.0) - exp(-col * 1.10);

  // wordmark
  vec4 m = texture2D(uMask, uv);
  float sharp = m.a;
  float glow = texture2D(uGlow, uv).a;

  float n = triNoise2d(uv * vec2(9.0, 5.0), 0.35);
  float wx = uv.x + (1.0 - uv.y) * 0.16 + n * 0.045;
  float reveal = 1.0 - smoothstep(uWipe - 0.015, uWipe + 0.055, wx);
  float edge = exp(-abs(wx - uWipe) * 30.0);

  float band = 0.5 + 0.5 * sin(uv.y * 44.0 - TAU * 2.0 * uPhase + n * 6.0);
  float huePhase = TAU * uPhase;
  vec3 shift = 0.5 + 0.5 * vec3(sin(huePhase), sin(huePhase + 2.09), sin(huePhase + 4.18));
  vec3 tcol = m.rgb * (0.72 + 0.28 * shift);
  tcol *= 0.92 + 0.34 * band;
  tcol = mix(vec3(dot(tcol, vec3(0.33))), tcol, 1.60);
  tcol = mix(tcol, vec3(1.0), 0.08);
  tcol *= 1.15;
  tcol += vec3(1.00, 1.00, 0.94) * pow(band, 16.0) * 0.40;
  tcol += vec3(0.90, 0.95, 1.00) * clamp(sharp - glow * 1.15, 0.0, 1.0) * 0.40;
  float textA = sharp * reveal * uText;
  float strip = exp(-pow((uv.y - 0.505) / 0.080, 2.0));
  col *= 1.0 - 0.42 * strip * uText * smoothstep(0.0, 0.30, reveal);
  float zone = clamp(glow * 3.0, 0.0, 1.0);
  float halo = glow * smoothstep(0.02, 0.45, reveal);
  col *= 1.0 - 0.82 * halo * uText;
  col = mix(col, tcol, clamp(textA, 0.0, 1.0));
  float bandMask = exp(-pow((uv.y - 0.505) / 0.095, 2.0));
  float sweep = exp(-abs(wx - uWipe) * 14.0) * bandMask * uText
              * (0.55 + 0.6 * fbm(vec2(uv.x * 7.0, uv.y * 3.0 + uPhase * 2.0)));
  col += vec3(0.35, 0.90, 0.65) * sweep * 0.05 * smoothstep(0.0, 0.15, reveal) * (1.0 - smoothstep(0.85, 1.0, reveal));
  col += vec3(0.40, 1.00, 0.70) * edge * reveal * uText * 0.75 * zone;
  col += vec3(0.08, 0.30, 0.24) * glow * uText * 0.30 * reveal;

  // vignette, dither
  float vig = smoothstep(1.15, 0.30, length((uv - 0.5) * vec2(1.0, 1.30)));
  col *= 0.62 + 0.38 * vig;
  col += (hash21(gl_FragCoord.xy + 0.5) - 0.5) / 255.0;

  if (uDebug > 0.5 && uDebug < 1.5) gl_FragColor = vec4(vec3(reveal), 1.0);
  else if (uDebug > 1.5 && uDebug < 2.5) gl_FragColor = vec4(vec3(sharp), 1.0);
  else if (uDebug > 2.5) gl_FragColor = vec4(vec3(glow), 1.0);
  else gl_FragColor = vec4(max(col, 0.0), 1.0);
}
