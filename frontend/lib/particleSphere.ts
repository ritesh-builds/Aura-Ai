import { vertexSource, fragmentSource } from "../src/components/orb/variants/particleShaders";

function spherePoints() {
  const rows = 132;
  const data: number[] = [];
  // Fixed seeds keep points attached to the surface across frames and resizes.
  let state = 127;
  function random() {
    state = (Math.imul(state, 1664525) + 1013904223) >>> 0;
    return state / 4294967296;
  }
  for (let row = 0; row < rows; row++) {
    const angle = (row + 0.5) * Math.PI / rows;
    const radius = Math.sin(angle);
    const count = Math.round(2 * rows * radius);
    for (let i = 0; i < count; i++) {
      const longitude = 2 * Math.PI * i / count;
      data.push(radius * Math.cos(longitude), Math.cos(angle), radius * Math.sin(longitude),
        random(), random(), random());
    }
  }
  return new Float32Array(data);
}

function compile(gl: WebGLRenderingContext, type: number, source: string) {
  const shader = gl.createShader(type);
  if (!shader) throw new Error("Shader allocation failed");
  gl.shaderSource(shader, source);
  gl.compileShader(shader);
  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
    const message = gl.getShaderInfoLog(shader);
    gl.deleteShader(shader);
    throw new Error(message || "Shader compilation failed");
  }
  return shader;
}

export function createParticleSurface(gl: WebGLRenderingContext) {
  const program = gl.createProgram();
  if (!program) throw new Error("WebGL program unavailable");
  try {
    for (const [type, source] of [
      [gl.VERTEX_SHADER, vertexSource],
      [gl.FRAGMENT_SHADER, fragmentSource],
    ] as const) {
      const shader = compile(gl, type, source);
      gl.attachShader(program, shader);
      gl.deleteShader(shader);
    }
    gl.linkProgram(program);
    if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
      throw new Error(gl.getProgramInfoLog(program) || "WebGL link failed");
    }
  } catch (error) {
    gl.deleteProgram(program);
    throw error;
  }

  const points = spherePoints();
  const buffer = gl.createBuffer();
  if (!buffer) {
    gl.deleteProgram(program);
    throw new Error("Vertex buffer unavailable");
  }
  gl.useProgram(program);
  gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
  gl.bufferData(gl.ARRAY_BUFFER, points, gl.STATIC_DRAW);
  const stride = 6 * Float32Array.BYTES_PER_ELEMENT;
  ["position", "seed"].forEach((name, index) => {
    const location = gl.getAttribLocation(program, name);
    gl.enableVertexAttribArray(location);
    gl.vertexAttribPointer(location, 3, gl.FLOAT, false, stride, index * stride / 2);
  });

  const viewport = gl.getUniformLocation(program, "viewport");
  const time = gl.getUniformLocation(program, "time");
  const sound = gl.getUniformLocation(program, "sound");
  const peak = gl.getUniformLocation(program, "peak");
  gl.enable(gl.BLEND);
  gl.blendFunc(gl.ONE, gl.ONE);
  gl.clearColor(0, 0, 0, 1);
  return {
    draw(seconds: number, volume: number, bass: number, mid: number, treble: number, transient: number) {
      const width = gl.drawingBufferWidth;
      const height = gl.drawingBufferHeight;
      gl.viewport(0, 0, width, height);
      gl.uniform2f(viewport, width, height);
      gl.uniform1f(time, seconds);
      gl.uniform4f(sound, volume, volume * bass, volume * mid, volume * treble);
      gl.uniform1f(peak, transient);
      gl.clear(gl.COLOR_BUFFER_BIT);
      gl.drawArrays(gl.POINTS, 0, points.length / 6);
    },
    dispose() {
      gl.deleteBuffer(buffer);
      gl.deleteProgram(program);
    },
  };
}
