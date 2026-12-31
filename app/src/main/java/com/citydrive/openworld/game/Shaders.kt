package com.citydrive.openworld.game

import android.opengl.GLES30
import android.util.Log

object Shaders {
    private const val TAG = "CityDriveShaders"

    /** Main PBR-inspired lit shader with hemisphere ambient, sun specular, Fresnel rim, fog, emissive & car headlights */
    const val WORLD_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
layout(location = 3) in vec4 aColor;

uniform mat4 uMVP;
uniform mat4 uModel;
uniform mat3 uNormalMat;

out vec3 vWorldPos;
out vec3 vNormal;
out vec2 vUv;
out vec4 vColor;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vNormal = normalize(uNormalMat * aNormal);
    vUv = aUv;
    vColor = aColor;
    gl_Position = uMVP * vec4(aPos, 1.0);
}
"""

    const val WORLD_FRAG = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec2 vUv;
in vec4 vColor;

uniform sampler2D uTex;
uniform float uUseTex;
uniform vec3 uCamPos;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uSkyAmbient;
uniform vec3 uGroundAmbient;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform float uSpecStrength;
uniform float uShininess;
uniform float uEmissive;       // 0..1 self illumination (lights, beacons)
uniform float uNightFactor;    // 0 day .. 1 night (brightens warm building windows)
uniform float uIsBuildingTex;  // 1 if window emissive mask should glow at night

// Active car headlight spotlight (optional)
uniform float uHeadlightOn;
uniform vec3 uHeadPos;
uniform vec3 uHeadDir;
uniform vec3 uHeadColor;

out vec4 fragColor;

void main() {
    vec4 texCol = mix(vec4(1.0), texture(uTex, vUv), uUseTex);
    vec4 base = texCol * vColor;
    if (base.a < 0.05) discard;

    vec3 N = normalize(vNormal);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uSunDir);

    // Hemisphere ambient lighting (warm ground bounce, cool sky fill)
    float hemi = N.y * 0.5 + 0.5;
    vec3 ambient = mix(uGroundAmbient, uSkyAmbient, hemi);

    // Directional sun diffuse with slight wrap so shadows stay rich, not black
    float ndl = max(dot(N, L), 0.0);
    float wrapDiff = max((dot(N, L) + 0.18) / 1.18, 0.0);
    vec3 diffuse = uSunColor * mix(ndl, wrapDiff, 0.25);

    // Blinn-Phong specular highlight
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), uShininess) * uSpecStrength * ndl;
    // Grazing Fresnel rim for car paint / glass feel
    float fresnel = pow(1.0 - max(dot(N, V), 0.0), 4.0) * uSpecStrength * 0.35;
    vec3 specular = uSunColor * spec + uSkyAmbient * fresnel;

    // Nighttime building window glow detection (bright/warm pixels on facade textures)
    float winGlow = 0.0;
    if (uIsBuildingTex > 0.5 && uNightFactor > 0.05) {
        float lum = dot(texCol.rgb, vec3(0.299, 0.587, 0.114));
        float isWarm = step(0.48, lum) * smoothstep(0.05, 0.3, texCol.r - texCol.b * 0.55);
        float isGlass = step(0.32, texCol.b) * smoothstep(0.04, 0.25, texCol.b - texCol.r);
        // Deterministic pseudo-random per window grid cell so only some rooms are lit
        vec2 cell = floor(vUv * vec2(8.0, 12.0));
        float rnd = fract(sin(dot(cell, vec2(12.9898, 78.233))) * 43758.5453);
        float lit = step(0.42, rnd);
        winGlow = (isWarm * 0.85 + isGlass * 0.45) * lit * uNightFactor;
    }

    // Car headlight spotlight pool on road/world
    vec3 headContrib = vec3(0.0);
    if (uHeadlightOn > 0.5) {
        vec3 toFrag = vWorldPos - uHeadPos;
        float dist = length(toFrag);
        if (dist < 42.0 && dist > 0.3) {
            vec3 dirToFrag = toFrag / dist;
            float spot = smoothstep(0.76, 0.94, dot(dirToFrag, normalize(uHeadDir)));
            float atten = 1.0 / (1.0 + 0.045 * dist + 0.008 * dist * dist);
            float hNdl = max(dot(N, -dirToFrag), 0.12);
            headContrib = uHeadColor * spot * atten * hNdl * 2.4;
        }
    }

    vec3 lit = base.rgb * (ambient + diffuse) + specular + headContrib * base.rgb;
    lit += base.rgb * uEmissive;
    lit += vec3(1.0, 0.84, 0.55) * winGlow * 0.95;

    // Subtle tone boost / ACES-like soft shoulder
    lit = lit / (lit + vec3(0.95)) * 1.65;

    // Exponential atmospheric distance fog
    float distCam = length(uCamPos - vWorldPos);
    float fogFactor = clamp(1.0 - exp(-pow(distCam * uFogDensity, 1.45)), 0.0, 1.0);
    vec3 finalCol = mix(lit, uFogColor, fogFactor);

    fragColor = vec4(finalCol, base.a);
}
"""

    /** Procedural atmospheric sky dome with sun disc, halo, drifting clouds, and stars at night */
    const val SKY_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
uniform mat4 uVP;

out vec3 vDir;

void main() {
    vDir = normalize(aPos);
    vec4 pos = uVP * vec4(aPos, 1.0);
    gl_Position = pos.xyww;
}
"""

    const val SKY_FRAG = """#version 300 es
precision highp float;

in vec3 vDir;

uniform vec3 uSunDir;
uniform vec3 uZenithColor;
uniform vec3 uHorizonColor;
uniform vec3 uSunColor;
uniform float uTime;
uniform float uNightFactor;

out vec4 fragColor;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash(i + vec2(0.0, 0.0)), hash(i + vec2(1.0, 0.0)), u.x),
        mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x),
        u.y
    );
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p *= 2.03;
        a *= 0.5;
    }
    return v;
}

void main() {
    vec3 d = normalize(vDir);
    float up = clamp(d.y, 0.0, 1.0);

    // Smooth atmospheric vertical gradient
    vec3 sky = mix(uHorizonColor, uZenithColor, pow(up, 0.52));

    // Warm horizon glow near sun azimuth
    float sunDot = max(dot(d, normalize(uSunDir)), 0.0);
    sky += uSunColor * pow(sunDot, 5.0) * 0.30 * (1.0 - uNightFactor * 0.5);
    sky += uSunColor * pow(sunDot, 64.0) * 0.55;
    // Crisp sun / moon disc
    float disc = smoothstep(0.9985, 0.9994, sunDot);
    sky = mix(sky, mix(vec3(1.0, 0.97, 0.88), vec3(0.92, 0.95, 1.0), uNightFactor) * 1.4, disc);

    // Soft drifting clouds above horizon
    if (d.y > 0.04) {
        vec2 uv = d.xz / (d.y + 0.18) * 1.35 + vec2(uTime * 0.008, uTime * 0.004);
        float c = fbm(uv);
        float cloudMask = smoothstep(0.50, 0.82, c) * smoothstep(0.04, 0.25, d.y);
        vec3 cloudCol = mix(vec3(0.98, 0.97, 0.95), uSunColor * 0.95 + vec3(0.25), 0.25);
        cloudCol = mix(cloudCol, vec3(0.14, 0.18, 0.28), uNightFactor);
        sky = mix(sky, cloudCol, cloudMask * 0.68);
    }

    // Subtle twinkling stars at night
    if (uNightFactor > 0.15 && d.y > 0.08) {
        vec2 sUv = floor(d.xz / (d.y + 0.25) * 190.0);
        float s = hash(sUv);
        if (s > 0.995) {
            float tw = 0.65 + 0.35 * sin(uTime * 3.0 + s * 100.0);
            sky += vec3(0.9, 0.94, 1.0) * tw * uNightFactor * smoothstep(0.08, 0.4, d.y);
        }
    }

    // Below horizon tint matches fog
    if (d.y < 0.0) {
        sky = mix(uHorizonColor, uHorizonColor * 0.55, clamp(-d.y * 4.0, 0.0, 1.0));
    }

    fragColor = vec4(sky, 1.0);
}
"""

    /** Animated shimmering lake water shader */
    const val WATER_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 2) in vec2 aUv;

uniform mat4 uMVP;
uniform float uTime;

out vec3 vWorldPos;
out vec2 vUv;

void main() {
    vec3 p = aPos;
    p.y += sin(p.x * 0.6 + uTime * 1.9) * 0.04 + cos(p.z * 0.5 + uTime * 1.5) * 0.03;
    vWorldPos = p;
    vUv = aUv;
    gl_Position = uMVP * vec4(p, 1.0);
}
"""

    const val WATER_FRAG = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec2 vUv;

uniform vec3 uCamPos;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uSkyColor;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform float uTime;

out vec4 fragColor;

void main() {
    vec2 p = vWorldPos.xz;
    float nx = cos(p.x * 1.1 + uTime * 2.1) * 0.09 + sin(p.y * 2.2 - uTime * 1.6) * 0.05;
    float nz = sin(p.y * 1.0 + uTime * 1.7) * 0.09 + cos(p.x * 2.0 + uTime * 2.3) * 0.05;
    vec3 N = normalize(vec3(nx, 1.0, nz));
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uSunDir);

    float fresnel = pow(1.0 - max(dot(N, V), 0.0), 3.0);
    vec3 deepCol = vec3(0.05, 0.23, 0.34);
    vec3 col = mix(deepCol, uSkyColor * 0.92, clamp(0.28 + fresnel * 0.65, 0.0, 0.92));

    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), 96.0);
    col += uSunColor * spec * 1.25;

    float distCam = length(uCamPos - vWorldPos);
    float fogFactor = clamp(1.0 - exp(-pow(distCam * uFogDensity, 1.45)), 0.0, 1.0);
    col = mix(col, uFogColor, fogFactor);

    fragColor = vec4(col, 0.86);
}
"""

    /** Soft ground contact shadow decal shader */
    const val SHADOW_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 2) in vec2 aUv;

uniform mat4 uMVP;
out vec2 vUv;

void main() {
    vUv = aUv;
    gl_Position = uMVP * vec4(aPos, 1.0);
}
"""

    const val SHADOW_FRAG = """#version 300 es
precision highp float;

in vec2 vUv;
uniform float uAlpha;
out vec4 fragColor;

void main() {
    vec2 d = vUv * 2.0 - 1.0;
    float dist = length(d);
    float a = smoothstep(1.0, 0.22, dist) * uAlpha;
    if (a < 0.01) discard;
    fragColor = vec4(0.03, 0.04, 0.06, a);
}
"""

    fun compileProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(prog)
            Log.e(TAG, "Program link error: $log")
            GLES30.glDeleteProgram(prog)
            return 0
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            Log.e(TAG, "Shader compile error ($type): $log")
        }
        return shader
    }
}
