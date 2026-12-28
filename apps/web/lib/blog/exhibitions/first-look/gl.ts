/** Thin WebGL2 helpers for the stone renderer. */

export interface Program {
  program: WebGLProgram
  uniforms: Map<string, WebGLUniformLocation>
}

function compile(gl: WebGL2RenderingContext, key: string, type: number, source: string): WebGLShader {
  const shader = gl.createShader(type)
  if (!shader) throw new Error(`stones: no shader for ${key}`)
  gl.shaderSource(shader, source)
  gl.compileShader(shader)
  if (gl.getShaderParameter(shader, gl.COMPILE_STATUS)) return shader
  // Quote the lines around the first error: the sources are assembled from chunks.
  const log = gl.getShaderInfoLog(shader) ?? ""
  const line = Number(/ERROR: 0:(\d+)/.exec(log)?.[1] ?? 0)
  const first = Math.max(0, line - 3)
  const excerpt = source
    .split("\n")
    .slice(first, line + 2)
    .map((text, i) => `${first + i + 1}: ${text.slice(0, 400)}`)
  throw new Error(`stones: GLSL ${key}\n${log}\n${excerpt.join("\n")}`)
}

export function linkProgram(gl: WebGL2RenderingContext, key: string, vertex: string, fragment: string): Program {
  const program = gl.createProgram()
  gl.attachShader(program, compile(gl, key, gl.VERTEX_SHADER, vertex))
  gl.attachShader(program, compile(gl, key, gl.FRAGMENT_SHADER, fragment))
  gl.bindAttribLocation(program, 0, "a")
  gl.linkProgram(program)
  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
    throw new Error(`stones: link ${key} ${gl.getProgramInfoLog(program)}`)
  }
  const uniforms = new Map<string, WebGLUniformLocation>()
  const count = Number(gl.getProgramParameter(program, gl.ACTIVE_UNIFORMS))
  for (let i = 0; i < count; i++) {
    const name = gl.getActiveUniform(program, i)?.name
    if (!name) continue
    const location = gl.getUniformLocation(program, name)
    if (location) uniforms.set(name.replace("[0]", ""), location)
  }
  return { program, uniforms }
}

export function createTexture(
  gl: WebGL2RenderingContext,
  width: number,
  height: number,
  internalFormat: number,
  type: number,
  data: Float32Array | null,
  filter: number,
  format: number = gl.RGBA,
): WebGLTexture {
  const texture = gl.createTexture()
  gl.bindTexture(gl.TEXTURE_2D, texture)
  gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1)
  gl.texImage2D(gl.TEXTURE_2D, 0, internalFormat, width, height, 0, format, type, data)
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, filter)
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, filter)
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE)
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE)
  return texture
}

/** Draws into `textures` (up to two), or to the canvas when there are none. */
export function setTarget(
  gl: WebGL2RenderingContext,
  framebuffer: WebGLFramebuffer,
  textures: readonly WebGLTexture[] | null,
  width: number,
  height: number,
): void {
  gl.bindFramebuffer(gl.FRAMEBUFFER, textures ? framebuffer : null)
  if (textures) {
    for (let i = 0; i < 2; i++) {
      gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0 + i, gl.TEXTURE_2D, textures[i] ?? null, 0)
    }
    gl.drawBuffers(textures.map((_, i) => gl.COLOR_ATTACHMENT0 + i))
  }
  gl.viewport(0, 0, width, height)
}

export function bindTexture(
  gl: WebGL2RenderingContext,
  { uniforms }: Program,
  name: string,
  texture: WebGLTexture,
  unit: number,
): void {
  const location = uniforms.get(name)
  if (!location) return
  gl.activeTexture(gl.TEXTURE0 + unit)
  gl.bindTexture(gl.TEXTURE_2D, texture)
  gl.uniform1i(location, unit)
}
