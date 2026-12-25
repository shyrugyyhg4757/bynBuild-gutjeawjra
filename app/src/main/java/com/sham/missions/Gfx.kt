package com.sham.missions

import android.opengl.GLES30 as G
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

private const val VS = """#version 300 es
layout(location=0) in vec3 aP; layout(location=1) in vec3 aN;
uniform mat4 uM, uVP, uLight;
out vec3 vW, vN, vL; out vec4 vS;
void main(){
  vec4 w = uM * vec4(aP,1.0);
  vW = w.xyz; vN = transpose(inverse(mat3(uM))) * aN;
  vL = aP * vec3(length(uM[0].xyz), length(uM[1].xyz), length(uM[2].xyz));
  vS = uLight * w; gl_Position = uVP * w;
}"""

private const val DEPTH_VS = """#version 300 es
layout(location=0) in vec3 aP; uniform mat4 uM, uVP;
void main(){ gl_Position = uVP * uM * vec4(aP,1.0); }"""

private const val DEPTH_FS = """#version 300 es
precision mediump float; void main(){}"""

private const val NOISE = """
float hash(vec2 p){ p = fract(p*vec2(123.34,456.21)); p += dot(p,p+45.32); return fract(p.x*p.y); }
float noise(vec2 p){ vec2 i=floor(p), f=fract(p); f=f*f*(3.0-2.0*f);
  return mix(mix(hash(i),hash(i+vec2(1,0)),f.x), mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),f.x), f.y); }
float fbm(vec2 p){ return 0.55*noise(p)+0.3*noise(p*2.1)+0.15*noise(p*4.3); }
"""

private const val FS = """#version 300 es
precision highp float; precision highp sampler2DShadow;
in vec3 vW, vN, vL; in vec4 vS; out vec4 o;
uniform vec3 uColor, uSun, uSunCol, uSky, uEye;
uniform int uMat; uniform float uTime, uNight, uClip; uniform vec2 uRes;
uniform sampler2DShadow uShadow; uniform sampler2D uRefl;
""" + NOISE + """
float shadow(){
  vec3 p = vS.xyz/vS.w*0.5+0.5;
  if(p.x<0.0||p.x>1.0||p.y<0.0||p.y>1.0||p.z>1.0) return 1.0;
  float s=0.0;
  for(int x=-2;x<=2;x++) for(int y=-2;y<=2;y++)
    s += texture(uShadow, vec3(p.xy+vec2(x,y)/1700.0, p.z-0.0009));
  return s/25.0;
}
void main(){
  if(vW.y < uClip) discard;
  vec3 n = normalize(vN), v = normalize(uEye-vW);
  if(dot(n,v) < 0.0 && uMat != 8) n = -n;
  vec3 a = pow(uColor, vec3(2.2)), emis = vec3(0);
  float rough = 0.8, bump = 0.0, scale = 1.0;
  vec2 uv = abs(n.y)>0.6 ? vW.xz : (abs(n.x)>abs(n.z) ? vW.zy : vW.xy);
  if(uMat==1){ a *= 0.7+0.6*noise(uv*9.0); rough = 0.45+0.5*noise(uv*0.6); bump=0.25; scale=14.0; }
  else if(uMat==2){
    vec2 b = uv*vec2(1.4,3.0); b.x += step(1.0,mod(b.y,2.0))*0.5;
    float m = step(0.05,fract(b.x))*step(0.09,fract(b.y));
    a *= (0.75+0.25*m)*(0.85+0.3*fbm(uv*2.0)); bump=0.12; scale=6.0;
    if(abs(n.y)<0.5 && vW.y>0.7){
      vec2 c = uv/vec2(2.1,2.3), f = fract(c);
      if(f.x>0.3 && f.x<0.7 && f.y>0.3 && f.y<0.8){
        bool frame = f.x<0.33||f.x>0.67||abs(f.x-0.5)<0.012||f.y<0.34||f.y>0.76;
        a = frame ? vec3(0.09,0.05,0.02) : vec3(0.02,0.04,0.07); rough = 0.12; bump=0.0;
        if(!frame && hash(floor(c))>0.55) emis = vec3(2.2,1.3,0.45)*uNight;
      }
    }
  }
  else if(uMat==3){ a = mix(a, a*0.22, step(0.62,fract(vW.y*0.9))); a *= 0.8+0.4*fbm(uv*3.0); rough=0.6; bump=0.1; scale=5.0; }
  else if(uMat==4){ a *= 0.92+0.16*fbm(vL.xy*60.0); rough=0.55; }
  else if(uMat==5){ a *= 0.85+0.3*noise((vL.xy+vL.z)*90.0); rough=0.9; }
  else if(uMat==6){ rough=0.22; }
  else if(uMat==7){ rough=0.05; }
  else if(uMat==9){ o = vec4(a*mix(1.0,4.0,uNight)*0.25, 1.0); return; }
  else if(uMat==10){ a *= 0.7+0.6*fbm(uv*0.8); bump=0.3; scale=3.0; }
  else if(uMat==11){ vec2 f=fract(uv*0.8); float m=step(0.03,f.x)*step(0.03,f.y);
    a *= (0.6+0.4*m)*(0.85+0.3*fbm(uv*1.5)); rough = 0.3+0.5*noise(uv*0.4); bump=0.07; scale=8.0; }
  else if(uMat==12){ a *= 0.55+0.9*noise(uv*11.0); bump=0.6; scale=9.0; }
  if(bump>0.0){
    float h = noise(uv*scale);
    vec3 g = abs(n.y)>0.6 ? vec3(noise(uv*scale+vec2(0.15,0))-h, 0.0, noise(uv*scale+vec2(0,0.15))-h)
           : (abs(n.x)>abs(n.z) ? vec3(0.0, noise(uv*scale+vec2(0,0.15))-h, noise(uv*scale+vec2(0.15,0))-h)
                                : vec3(noise(uv*scale+vec2(0.15,0))-h, noise(uv*scale+vec2(0,0.15))-h, 0.0));
    n = normalize(n - g*bump*3.0);
  }
  bool water = uMat==8 || uMat==13;
  if(water){
    vec2 p = vW.xz*(uMat==8?2.2:0.7);
    n = normalize(vec3(noise(p+uTime*0.7)-noise(p-uTime*0.5+7.0), 4.0, noise(p*1.3-uTime*0.6)-noise(p+uTime*0.4+3.0)));
    rough = 0.05;
  }
  float sh = shadow(), nl = dot(n,uSun);
  vec3 diff = vec3(max(nl,0.0))*sh;
  if(uMat==4) diff = vec3(max((nl+0.5)/1.5,0.0))*mix(0.55,1.0,sh) + vec3(0.22,0.04,0.02)*(1.0-smoothstep(0.0,0.6,abs(nl)));
  vec3 amb = mix(vec3(0.16,0.12,0.09), uSky*0.75, n.y*0.5+0.5);
  float ao = mix(0.55, 1.0, smoothstep(0.0, 1.8, vW.y));
  if(uMat==8||uMat==11||uMat==1||uMat==10) ao = 1.0;
  vec3 h = normalize(uSun+v);
  float spec = pow(max(dot(n,h),0.0), mix(300.0,6.0,rough))*(1.0-rough)*1.6;
  vec3 col = a*(amb*ao + uSunCol*diff) + uSunCol*spec*sh;
  float fres = pow(1.0-max(dot(n,v),0.0), 4.0);
  if(uMat>=4 && uMat<=7) col += uSky*fres*(uMat>=6 ? 0.9 : 0.3);
  if(water){
    vec3 mirror = uMat==8 ? texture(uRefl, gl_FragCoord.xy/uRes + n.xz*0.04).rgb*4.0 : uSky;
    vec2 p = vW.xz*3.0;
    float c = 1.0-abs(noise(p+uTime)-noise(p*1.4-uTime*0.8));
    col = col*0.6 + vec3(0.25,0.7,0.8)*pow(c,9.0)*0.35*(0.3+sh);
    col = mix(col, mirror, clamp(0.2+fres*0.8,0.0,1.0)) + uSunCol*spec*sh;
  }
  // مصابيح الشوارع ليلًا
  if(uNight>0.5){
    vec2 q = vec2(mod(vW.x,12.0)-6.0, abs(vW.z)-18.0);
    if(abs(vW.x)<22.0) col += a*vec3(2.0,1.3,0.6)*exp(-(dot(q,q)+(vW.y-3.0)*(vW.y-3.0))*0.07);
    col += emis;
  }
  float d = length(vW-uEye);
  float fog = 1.0-exp(-max(d-12.0,0.0)*0.006*exp(-max(vW.y,0.0)*0.06));
  vec3 fc = uSky + uSunCol*pow(max(dot(-v,uSun),0.0),8.0)*0.3;
  o = vec4(mix(col, fc, fog)*0.25, 1.0);
}"""

private const val POST_VS = """#version 300 es
out vec2 uv; void main(){ uv = vec2((gl_VertexID<<1)&2, gl_VertexID&2); gl_Position = vec4(uv*2.0-1.0,0,1); }"""

private const val POST_FS = """#version 300 es
precision highp float; in vec2 uv; out vec4 o;
uniform sampler2D uTex; uniform mat4 uInv; uniform vec3 uSun, uSunCol, uSky, uEye; uniform float uTime, uNight;
""" + NOISE + """
void main(){
  vec4 s = textureLod(uTex, uv, 0.0);
  vec3 c = s.rgb*4.0;
  if(s.a < 0.5){
    vec4 f = uInv*vec4(uv*2.0-1.0, 1.0, 1.0);
    vec3 d = normalize(f.xyz/f.w - uEye);
    c = mix(uSky, uSky*vec3(0.35,0.5,0.85), clamp(d.y*2.0,0.0,1.0));
    float sd = max(dot(d,uSun),0.0);
    c += uSunCol*(pow(sd,900.0)*5.0 + pow(sd,8.0)*0.15);
    if(d.y>0.02){
      vec2 p = d.xz/(d.y+0.15)*2.0 + uTime*0.01;
      c = mix(c, uSunCol*0.25+uSky, smoothstep(0.5,0.85,fbm(p*1.3))*0.8);
      c += step(0.994, hash(floor(d.xz/(d.y+0.3)*200.0)))*uNight*0.8;
    }
  }
  vec3 bloom = vec3(0);
  for(int l=2;l<=5;l++){
    vec2 t = exp2(float(l))/vec2(textureSize(uTex,0));
    for(int i=0;i<4;i++){
      vec2 off = vec2(i%2==0?-0.5:0.5, i<2?-0.5:0.5)*t;
      bloom += max(textureLod(uTex, uv+off, float(l)).rgb*4.0-1.6, 0.0);
    }
  }
  c += bloom*0.06;
  c = clamp((c*(2.51*c+0.03))/(c*(2.43*c+0.59)+0.14), 0.0, 1.0);
  c = pow(c, vec3(1.0/2.2));
  c *= 1.0 - 0.25*dot(uv-0.5, uv-0.5);
  o = vec4(c + (hash(uv*913.0)-0.5)/255.0, 1.0);
}"""

class Gfx(private val game: Game, private val progress: (Int, String?) -> Unit) : GLSurfaceView.Renderer, Sink {
    private val vaos = IntArray(4)
    private val counts = IntArray(4)
    private var main = 0
    private var depth = 0
    private var post = 0
    private val locs = HashMap<String, Int>()
    private var w = 1
    private var h = 1
    private var rw = 1
    private var rh = 1
    private val scene = IntArray(3) // fbo, tex, depth
    private val refl = IntArray(3)
    private var shadowFbo = 0
    private var shadowTex = 0
    private var scale = -1
    private var shadowPass = false
    private var last = 0L
    private var failed = false
    private val pen = Pen(this)
    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val vp = FloatArray(16)
    private val light = FloatArray(16)
    private val inv = FloatArray(16)
    private val tmp = FloatArray(16)
    private var uM = 0
    private var uColor = -1
    private var uMat = -1

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        locs.clear(); scale = -1; failed = false
        try {
            progress(15, null)
            main = program(VS, FS); depth = program(DEPTH_VS, DEPTH_FS); post = program(POST_VS, POST_FS)
            progress(60, null)
            meshes()
            progress(85, null)
            shadowTex = texture(G.GL_DEPTH_COMPONENT24, 2048, 2048, G.GL_LINEAR)
            G.glTexParameteri(G.GL_TEXTURE_2D, G.GL_TEXTURE_COMPARE_MODE, G.GL_COMPARE_REF_TO_TEXTURE)
            shadowFbo = gen { G.glGenFramebuffers(1, it, 0) }
            G.glBindFramebuffer(G.GL_FRAMEBUFFER, shadowFbo)
            G.glFramebufferTexture2D(G.GL_FRAMEBUFFER, G.GL_DEPTH_ATTACHMENT, G.GL_TEXTURE_2D, shadowTex, 0)
            G.glDrawBuffers(1, intArrayOf(G.GL_NONE), 0)
            G.glReadBuffer(G.GL_NONE)
            scene.fill(0); refl.fill(0)
            progress(100, null)
        } catch (e: RuntimeException) {
            failed = true
            Log.e("Sham", "GL init", e)
            progress(0, "جهازك ما قدر يشغّل الرسوميات:\n${e.message}")
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { w = width; h = height; scale = -1 }

    private fun gen(f: (IntArray) -> Unit) = IntArray(1).also(f)[0]

    private fun program(vs: String, fs: String): Int {
        fun shader(type: Int, src: String): Int {
            val s = G.glCreateShader(type)
            G.glShaderSource(s, src); G.glCompileShader(s)
            val ok = gen { G.glGetShaderiv(s, G.GL_COMPILE_STATUS, it, 0) }
            if (ok == 0) throw RuntimeException(G.glGetShaderInfoLog(s))
            return s
        }
        val p = G.glCreateProgram()
        G.glAttachShader(p, shader(G.GL_VERTEX_SHADER, vs))
        G.glAttachShader(p, shader(G.GL_FRAGMENT_SHADER, fs))
        G.glLinkProgram(p)
        if (gen { G.glGetProgramiv(p, G.GL_LINK_STATUS, it, 0) } == 0) throw RuntimeException(G.glGetProgramInfoLog(p))
        return p
    }

    private fun loc(p: Int, n: String) = locs.getOrPut("$p$n") { G.glGetUniformLocation(p, n) }

    private fun texture(format: Int, tw: Int, th: Int, filter: Int, levels: Int = 1): Int {
        val t = gen { G.glGenTextures(1, it, 0) }
        G.glBindTexture(G.GL_TEXTURE_2D, t)
        G.glTexStorage2D(G.GL_TEXTURE_2D, levels, format, tw, th)
        G.glTexParameteri(G.GL_TEXTURE_2D, G.GL_TEXTURE_MIN_FILTER, if (levels > 1) G.GL_LINEAR_MIPMAP_LINEAR else filter)
        G.glTexParameteri(G.GL_TEXTURE_2D, G.GL_TEXTURE_MAG_FILTER, filter)
        G.glTexParameteri(G.GL_TEXTURE_2D, G.GL_TEXTURE_WRAP_S, G.GL_CLAMP_TO_EDGE)
        G.glTexParameteri(G.GL_TEXTURE_2D, G.GL_TEXTURE_WRAP_T, G.GL_CLAMP_TO_EDGE)
        return t
    }

    private fun target(t: IntArray, tw: Int, th: Int, levels: Int) {
        if (t[0] != 0) {
            G.glDeleteFramebuffers(1, t, 0); G.glDeleteTextures(1, t, 1); G.glDeleteRenderbuffers(1, t, 2)
        }
        t[1] = texture(G.GL_RGB10_A2, tw, th, G.GL_LINEAR, levels)
        t[2] = gen { G.glGenRenderbuffers(1, it, 0) }
        G.glBindRenderbuffer(G.GL_RENDERBUFFER, t[2])
        G.glRenderbufferStorage(G.GL_RENDERBUFFER, G.GL_DEPTH_COMPONENT24, tw, th)
        t[0] = gen { G.glGenFramebuffers(1, it, 0) }
        G.glBindFramebuffer(G.GL_FRAMEBUFFER, t[0])
        G.glFramebufferTexture2D(G.GL_FRAMEBUFFER, G.GL_COLOR_ATTACHMENT0, G.GL_TEXTURE_2D, t[1], 0)
        G.glFramebufferRenderbuffer(G.GL_FRAMEBUFFER, G.GL_DEPTH_ATTACHMENT, G.GL_RENDERBUFFER, t[2])
    }

    private fun resize() {
        scale = game.save.quality
        // 0 = خفيفة، 1 = عالية، 2 = كاملة
        val f = min(floatArrayOf(0.55f, 0.8f, 1f)[scale], 2560f / w)
        rw = max(1, (w * f).toInt()); rh = max(1, (h * f).toInt())
        var levels = 1
        while (levels < 6 && (min(rw, rh) shr levels) > 0) levels++
        target(scene, rw, rh, levels)
        target(refl, rw, rh, 1)
    }

    private fun mesh(i: Int, v: List<Float>, idx: List<Int>) {
        val vb = ByteBuffer.allocateDirect(v.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        v.forEach { vb.put(it) }; vb.position(0)
        val ib = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        idx.forEach { ib.put(it.toShort()) }; ib.position(0)
        vaos[i] = gen { G.glGenVertexArrays(1, it, 0) }
        G.glBindVertexArray(vaos[i])
        val buf = IntArray(2)
        G.glGenBuffers(2, buf, 0)
        G.glBindBuffer(G.GL_ARRAY_BUFFER, buf[0])
        G.glBufferData(G.GL_ARRAY_BUFFER, v.size * 4, vb, G.GL_STATIC_DRAW)
        G.glBindBuffer(G.GL_ELEMENT_ARRAY_BUFFER, buf[1])
        G.glBufferData(G.GL_ELEMENT_ARRAY_BUFFER, idx.size * 2, ib, G.GL_STATIC_DRAW)
        G.glEnableVertexAttribArray(0); G.glVertexAttribPointer(0, 3, G.GL_FLOAT, false, 24, 0)
        G.glEnableVertexAttribArray(1); G.glVertexAttribPointer(1, 3, G.GL_FLOAT, false, 24, 12)
        G.glBindVertexArray(0)
        counts[i] = idx.size
    }

    private fun meshes() {
        var v = ArrayList<Float>()
        var x = ArrayList<Int>()
        fun vert(px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float) { v.addAll(listOf(px, py, pz, nx, ny, nz)) }
        fun quad(a: Int, b: Int, c: Int, d: Int) { x.addAll(listOf(a, b, c, a, c, d)) }
        fun flush(i: Int) { mesh(i, v, x); v = ArrayList(); x = ArrayList() }
        for (axis in 0..2) for (s in floatArrayOf(-1f, 1f)) {
            val base = v.size / 6
            for ((a, b) in listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)) {
                val p = FloatArray(3); val n = FloatArray(3)
                p[axis] = s * 0.5f; p[(axis + 1) % 3] = a * 0.5f; p[(axis + 2) % 3] = b * 0.5f; n[axis] = s
                vert(p[0], p[1], p[2], n[0], n[1], n[2])
            }
            quad(base, base + 1, base + 2, base + 3)
        }
        flush(CUBE)
        val seg = 20
        val rings = 14
        for (r in 0..rings) for (s in 0..seg) {
            val t = r * PI.toFloat() / rings
            val f = s * 2 * PI.toFloat() / seg
            val nx = sin(t) * cos(f); val ny = cos(t); val nz = sin(t) * sin(f)
            vert(nx * 0.5f, ny * 0.5f, nz * 0.5f, nx, ny, nz)
        }
        for (r in 0 until rings) for (s in 0 until seg) {
            val a = r * (seg + 1) + s
            quad(a, a + 1, a + seg + 2, a + seg + 1)
        }
        flush(BALL)
        for ((id, top) in listOf(TUBE to 0.5f, CONE to 0f)) {
            for (s in 0..seg) {
                val f = s * 2 * PI.toFloat() / seg
                val ny = 0.5f - top
                vert(cos(f) * 0.5f, -0.5f, sin(f) * 0.5f, cos(f), ny, sin(f))
                vert(cos(f) * top, 0.5f, sin(f) * top, cos(f), ny, sin(f))
            }
            for (s in 0 until seg) quad(s * 2, s * 2 + 1, s * 2 + 3, s * 2 + 2)
            for ((y, r) in listOf(-0.5f to 0.5f, 0.5f to top)) {
                val c = v.size / 6
                vert(0f, y, 0f, 0f, y * 2, 0f)
                for (s in 0..seg) {
                    val f = s * 2 * PI.toFloat() / seg
                    vert(cos(f) * r, y, sin(f) * r, 0f, y * 2, 0f)
                }
                for (s in 0 until seg) x.addAll(listOf(c, c + 1 + s, c + 2 + s))
            }
            flush(id)
        }
    }

    override fun draw(mesh: Int, m: FloatArray, color: Int, mat: Int) {
        if (shadowPass && (mat == POOL || mat == SEA || mat == GLOW)) return
        G.glUniformMatrix4fv(uM, 1, false, m, 0)
        if (!shadowPass) {
            G.glUniform3f(uColor, (color shr 16 and 255) / 255f, (color shr 8 and 255) / 255f, (color and 255) / 255f)
            G.glUniform1i(uMat, mat)
        }
        G.glBindVertexArray(vaos[mesh])
        G.glDrawElements(G.GL_TRIANGLES, counts[mesh], G.GL_UNSIGNED_SHORT, 0)
    }

    private fun drawScene(eyeX: Float, eyeZ: Float, skipWater: Boolean) {
        if (game.mode != Mode.BUS) for (o in game.world.objs) {
            if (skipWater && o.mat == POOL) continue
            val dx = o.m[12] - eyeX
            val dz = o.m[14] - eyeZ
            val far = 70f + o.r
            if (o.r > 3f || dx * dx + dz * dz < far * far) draw(o.mesh, o.m, o.color, o.mat)
        }
        game.draw(pen)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        if (failed) return
        game.update(dt)
        if (scale != game.save.quality) resize()

        val night = game.save.night
        val sun = if (night) floatArrayOf(-0.35f, 0.75f, 0.4f) else floatArrayOf(0.45f, 0.7f, 0.55f)
        val len = sqrt(sun[0] * sun[0] + sun[1] * sun[1] + sun[2] * sun[2])
        for (i in 0..2) sun[i] /= len
        val sunCol = if (night) floatArrayOf(0.12f, 0.18f, 0.35f) else floatArrayOf(2.3f, 1.95f, 1.5f)
        val sky = if (night) floatArrayOf(0.015f, 0.025f, 0.065f) else floatArrayOf(0.48f, 0.62f, 0.82f)

        val c = game.camera()
        val bus = game.mode == Mode.BUS
        val cx = if (bus) 0f else game.player.x
        val cz = if (bus) 0f else game.player.z
        Matrix.orthoM(proj, 0, -32f, 32f, -32f, 32f, 1f, 130f)
        Matrix.setLookAtM(view, 0, cx + sun[0] * 60, sun[1] * 60, cz + sun[2] * 60, cx, 0f, cz, 0f, 1f, 0f)
        Matrix.multiplyMM(light, 0, proj, 0, view, 0)

        // 1) الظلال
        shadowPass = true
        G.glEnable(G.GL_DEPTH_TEST)
        G.glBindFramebuffer(G.GL_FRAMEBUFFER, shadowFbo)
        G.glViewport(0, 0, 2048, 2048)
        G.glClear(G.GL_DEPTH_BUFFER_BIT)
        G.glUseProgram(depth)
        uM = loc(depth, "uM")
        G.glUniformMatrix4fv(loc(depth, "uVP"), 1, false, light, 0)
        // سقف الباص يحجب الشمس، لذلك لا ظلال داخله
        if (!bus) drawScene(cx, cz, true)
        shadowPass = false

        Matrix.perspectiveM(proj, 0, if (game.view == 1 && game.mode == Mode.PLAY) 70f else 55f, w.toFloat() / h, 0.08f, 400f)
        Matrix.setLookAtM(view, 0, c[0], c[1], c[2], c[3], c[4], c[5], 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        G.glUseProgram(main)
        uM = loc(main, "uM"); uColor = loc(main, "uColor"); uMat = loc(main, "uMat")
        G.glUniformMatrix4fv(loc(main, "uLight"), 1, false, light, 0)
        G.glUniform3fv(loc(main, "uSun"), 1, sun, 0)
        G.glUniform3fv(loc(main, "uSunCol"), 1, sunCol, 0)
        G.glUniform3fv(loc(main, "uSky"), 1, sky, 0)
        G.glUniform1f(loc(main, "uTime"), game.time)
        G.glUniform1f(loc(main, "uNight"), if (night) 1f else 0f)
        G.glUniform2f(loc(main, "uRes"), rw.toFloat(), rh.toFloat())
        G.glActiveTexture(G.GL_TEXTURE0); G.glBindTexture(G.GL_TEXTURE_2D, shadowTex)
        G.glUniform1i(loc(main, "uShadow"), 0)
        G.glUniform1i(loc(main, "uRefl"), 1)
        G.glClearColor(sky[0] * 0.25f, sky[1] * 0.25f, sky[2] * 0.25f, 0f)
        G.glViewport(0, 0, rw, rh)

        // 2) الانعكاس المستوي لماء البحرة
        G.glActiveTexture(G.GL_TEXTURE1); G.glBindTexture(G.GL_TEXTURE_2D, 0)
        G.glBindFramebuffer(G.GL_FRAMEBUFFER, refl[0])
        G.glClear(G.GL_COLOR_BUFFER_BIT or G.GL_DEPTH_BUFFER_BIT)
        if (!bus && hypot(c[0], c[2]) < 14f) {
            Matrix.setIdentityM(tmp, 0)
            Matrix.translateM(tmp, 0, 0f, 0.7f, 0f)
            Matrix.scaleM(tmp, 0, 1f, -1f, 1f)
            Matrix.multiplyMM(inv, 0, vp, 0, tmp, 0)
            G.glUniformMatrix4fv(loc(main, "uVP"), 1, false, inv, 0)
            G.glUniform3f(loc(main, "uEye"), c[0], 0.7f - c[1], c[2])
            G.glUniform1f(loc(main, "uClip"), 0.36f)
            drawScene(c[0], c[2], true)
        }

        // 3) المشهد
        G.glBindFramebuffer(G.GL_FRAMEBUFFER, scene[0])
        G.glClear(G.GL_COLOR_BUFFER_BIT or G.GL_DEPTH_BUFFER_BIT)
        G.glActiveTexture(G.GL_TEXTURE1); G.glBindTexture(G.GL_TEXTURE_2D, refl[1])
        G.glUniformMatrix4fv(loc(main, "uVP"), 1, false, vp, 0)
        G.glUniform3f(loc(main, "uEye"), c[0], c[1], c[2])
        G.glUniform1f(loc(main, "uClip"), -1000f)
        drawScene(c[0], c[2], false)

        // 4) التوهج و ACES
        G.glDisable(G.GL_DEPTH_TEST)
        G.glBindVertexArray(0)
        G.glActiveTexture(G.GL_TEXTURE0); G.glBindTexture(G.GL_TEXTURE_2D, scene[1])
        G.glGenerateMipmap(G.GL_TEXTURE_2D)
        G.glBindFramebuffer(G.GL_FRAMEBUFFER, 0)
        G.glViewport(0, 0, w, h)
        G.glUseProgram(post)
        Matrix.invertM(inv, 0, vp, 0)
        G.glUniform1i(loc(post, "uTex"), 0)
        G.glUniformMatrix4fv(loc(post, "uInv"), 1, false, inv, 0)
        G.glUniform3fv(loc(post, "uSun"), 1, sun, 0)
        G.glUniform3fv(loc(post, "uSunCol"), 1, sunCol, 0)
        G.glUniform3fv(loc(post, "uSky"), 1, sky, 0)
        G.glUniform3f(loc(post, "uEye"), c[0], c[1], c[2])
        G.glUniform1f(loc(post, "uTime"), game.time)
        G.glUniform1f(loc(post, "uNight"), if (night) 1f else 0f)
        G.glDrawArrays(G.GL_TRIANGLES, 0, 3)
    }
}
