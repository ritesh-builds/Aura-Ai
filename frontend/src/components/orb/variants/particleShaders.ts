export const vertexSource = `
precision highp float;
attribute vec3 position;
attribute vec3 seed;
uniform vec2 viewport;
uniform float time;
uniform vec4 sound;
uniform float peak;
varying mediump float light;
varying mediump float halo;

void main() {
  vec3 p = position;
  float level = sound.x;
  // Rotate the sample grid slowly while keeping both poles away from the silhouette.
  float yaw = 0.045 * time;
  p.xz = mat2(cos(yaw), sin(yaw), -sin(yaw), cos(yaw)) * p.xz;
  p.yz = mat2(0.8, 0.6, -0.6, 0.8) * p.yz;
  p.xy = mat2(0.96, 0.28, -0.28, 0.96) * p.xy;

  float edge = 1.0 - smoothstep(0.0, 0.46, abs(p.z));
  float a = dot(p, vec3(5.0, 3.0, -1.5)) - 0.52 * time;
  float b = dot(p, vec3(-3.0, 8.0, 4.0)) + 0.35 * time;
  float drift = sin(a + 1.3 * sin(b)) + 0.45 * sin(2.3 * b + a);
  float ripple = sin(13.0 * p.y - 4.7 * time + 1.7 * sin(a))
               + 0.55 * sin(18.0 * p.x + 3.4 * time + sin(b));
  float dust = smoothstep(0.79, 1.0, seed.x);
  float offset = 0.013 * drift + (0.043 * level + 0.033 * sound.z) * ripple
               + 0.044 * sound.y * sin(b + time * 2.4)
               + dust * (0.055 + 0.046 * peak + 0.03 * sound.w) * (0.5 + seed.z);
  // Keep the brightest syllables inside the viewport.
  offset = clamp(offset, -0.24, 0.28);
  // Each patch has its own phase. There is no periodic whole-sphere scale.
  vec2 projected = p.xy * (1.0 + offset);
  float diameter = min(viewport.x, viewport.y) * 0.77;
  gl_Position = vec4(projected * diameter / viewport, 0.0, 1.0);
  float front = smoothstep(-0.3, 0.65, p.z);
  float band = 0.5 + 0.5 * sin(2.0 * a - b + time);
  float rim = edge * edge * (0.26 + 0.56 * band + 0.35 * level);
  light = (0.019 + 0.145 * front + rim + 0.08 * level) *
          (0.5 + 0.62 * seed.y) * (1.0 - 0.58 * dust);
  halo = 0.05 + edge * (0.12 + 0.18 * peak);
  gl_PointSize = max(1.4, diameter * 0.0083 * (0.72 + 0.36 * seed.z + 0.24 * edge));
}
`;

export const fragmentSource = `
precision mediump float;
varying mediump float light;
varying mediump float halo;

void main() {
  float d = length(gl_PointCoord - 0.5) * 2.0;
  float core = 1.0 - smoothstep(0.42, 0.73, d);
  float glow = 1.0 - smoothstep(0.15, 1.0, d);
  gl_FragColor = vec4(vec3(light * (core + halo * glow)), 1.0);
}
`;
