// Clockwise from the right. Both rendering paths use the same silhouette.
export const contourProfile = [
  1.033, .996, .966, 1.014, .974, .971, .991, 1.024,
  1.003, .964, .964, .933, .989, .951, .992, .990,
  .976, .985, 1.015, .964, .983, 1.006, 1.039, .957,
  .998, 1.002, .983, .948, 1.025, .978, 1.006, .989,
];

// An equidistant grid on a hemisphere. Foreshortening packs the rows
// together at the horizon without drawing a solid ring or a centre light.
export const particleVertex = `#version 300 es
precision highp float;

uniform vec2 viewport;
uniform float time;
uniform vec4 sound;
uniform int layer;
out float brightness;
out float dotRadius;

const float TAU = 6.2831853;
float hash(float x) {
  vec3 p = fract(vec3(x) * vec3(.1031, .11369, .13787));
  p += dot(p, p.yzx + 19.19);
  return fract((p.x + p.y) * p.z);
}

vec2 polar(float angle) { return vec2(cos(angle), sin(angle)); }

// Clockwise from the right. The broad lobes stay put while individual
// sheets of points lift and fall across the silhouette.
float contour(float angle) {
  const float profile[32] = float[32](${contourProfile.join(",")});
  float f = fract(angle/TAU) * 32.;
  int i = int(f);
  return mix(profile[i],profile[(i+1)%32],smoothstep(0.,1.,fract(f)));
}

float swell(float a, float z) {
  return .44*sin(5.*a + 4.*z + time*.74)
       + .27*sin(9.*a - 6.*z - time*.81)
       + .18*sin(14.*a + 8.*z + time*1.12)
       + .11*sin(25.*a - 6.*z + time*.65);
}

void main() {
  float id = float(gl_VertexID);
  float seed = hash(id+31.);
  float grain = hash(id+817.);
  float gain = sound.x;
  float bass = sound.y;
  float mids = sound.z;
  float highs = sound.w;
  float a, angle, spread;
  if (layer == 0) {
    // The centre has a dim, regular lattice. Split the grid into octants
    // so the horizontal, vertical and diagonal ridges meet at the origin.
    vec2 grid = vec2(mod(id,119.),floor(id/119.)) - 59.;
    float ring = max(abs(grid.x),abs(grid.y));
    vec2 direction = grid / max(1.,ring);
    a = ring == 0. ? 0. : atan(direction.y,direction.x);
    angle = ring * (.024 + .0044*smoothstep(7.,58.,ring));
    float spoke = abs(abs(direction.x)-abs(direction.y));
    float edge = min(min(abs(direction.x),abs(direction.y)),spoke);
    a += .007*sin(8.*a + time*.42)*sin(angle*5.) + .014*sin(4.*a)*angle;
    a += .008*sin(time*.37+angle*4.);
    spread = max(0.,angle-.46);
    float holes = sin(9.*a+angle*11.+time*.26) * cos(angle*17.-3.*a-time*.24);
    float mask = smoothstep(-.24,.52,holes+grain*.42+.14);
    brightness = mix(.066,.246,smoothstep(.03,1.,angle)) *
                 mix(1.,mask,smoothstep(.19,.81,angle))*(.7+.5*grain);
    brightness += (1.-smoothstep(0.,.07,edge))*.092;
  } else {
    // A thinner, irregular second sheet breaks into small groups of
    // scattered dots outside the main surface.
    a = mod(id, 282.)*TAU/282. + .009*seed + .024*sin(.43*time);
    angle = 1.11 + .84 * hash(id+77.);
    float clump = .5+.5*sin(23.*a+time*.42+2.*cos(8.*a-time*.31));
    spread = (.065+.105*clump+.035*sin(13.*a+time*.32)) * seed*seed;
    brightness = (.105+.32*grain)*(.53+.47*clump);
  }

  float z = cos(angle);
  float radial = sin(angle);
  float rim = exp(-16.*z*z);
  float noise = swell(a,z);
  float rough = .008*sin(17.*a+z*13.+time) + .005*sin(31.*a-time*.7+z*11.);
  float shape = 1.+(contour(a)-1.)*radial + rough*radial;
  shape += (.009+.069*gain+.114*mids)*noise * radial;
  shape += .004*sin(time*1.1)+.156*gain+.051*bass;
  if (layer == 0) {
    float fold = sin(9.*a+z*16.+time*.65)*cos(18.*a-time*.33+z*9.);
    shape += spread*(.031*fold + .016*sin(8.*z+6.*a-time*.5));
    shape += spread*(.011+.024*rim)*(seed-.5);
    float crest = .45+.55*pow(abs(sin(6.*a+noise*4.-time*.43)),2.);
    brightness += rim*(.205+.53*grain)*crest;
    if (seed < .27*rim) brightness *= .12;
    if (seed > .9986) brightness = .68+.32*grain;
  } else {
    shape += (spread-.024)*(.93+.85*highs) + .037*sin(16.*a+time*.7+z*7.);
    brightness += .18*rim*grain;
  }
  // Keep even the loudest transients inside the drawing area.
  float radius = radial*shape;
  if (radius > 1.22) radius = 1.22+.15*(1.-exp(-(radius-1.22)/.15));
  vec2 pos = polar(a) * radius;
  gl_Position = vec4(pos*vec2(viewport.y/viewport.x,-1.)*.72,0.,1.);
  dotRadius = viewport.y * .00224 * (.95 + .1*seed + .19*gain);
  gl_PointSize = 2.*dotRadius + 1.4;
  brightness = min(1.,brightness*(1.+.72*gain+.65*highs));
}`;

export const particleFragment = `#version 300 es
precision highp float;
in float brightness;
in float dotRadius;
out vec4 color;

void main() {
  float distanceToCentre = length(gl_PointCoord-.5)*(2.*dotRadius+1.4);
  float disc = 1.-smoothstep(dotRadius-.55,dotRadius+.55,distanceToCentre);
  color = vec4(brightness*disc);
}`;
