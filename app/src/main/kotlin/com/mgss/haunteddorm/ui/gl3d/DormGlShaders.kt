package com.mgss.haunteddorm.ui.gl3d

internal object DormGlShaders {
    val sceneVertex = """
        #version 300 es
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;
        layout(location = 3) in vec4 aColor;
        layout(location = 4) in float aEmit;
        uniform mat4 uMvp;
        uniform mat4 uModel;
        uniform mat3 uNormalMat;
        uniform vec4 uAnimParams;
        out vec3 vWorld;
        out vec3 vNormal;
        out vec2 vUv;
        out vec4 vColor;
        out float vEmit;
        vec3 rotateAroundX(vec3 v, float a) {
            float c = cos(a);
            float s = sin(a);
            return vec3(v.x, v.y * c - v.z * s, v.y * s + v.z * c);
        }
        vec3 rotateAroundY(vec3 v, float a) {
            float c = cos(a);
            float s = sin(a);
            return vec3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c);
        }
        void main() {
            vec3 pos = aPosition;
            vec3 nrm = aNormal;
            float mode = uAnimParams.w;
            if (mode > 0.5 && mode < 1.5) {
                // Survivor bipedal stride & counter-phase arm/lantern swing
                float phase = uAnimParams.x;
                float blend = uAnimParams.y;
                float h = clamp(pos.y / 0.94, 0.0, 1.0);
                float side = smoothstep(-0.025, 0.025, pos.x) * 2.0 - 1.0;
                float innerX = 1.0 - smoothstep(0.11, 0.16, abs(pos.x));
                float legMask = (1.0 - smoothstep(0.32, 0.48, h)) * innerX;
                float armMask = smoothstep(0.10, 0.15, abs(pos.x)) * smoothstep(0.16, 0.30, h) * (1.0 - smoothstep(0.68, 0.78, h));
                float legAngle = sin(phase) * side * blend * 0.50;
                float armAngle = -sin(phase) * side * blend * 0.40;
                float hipY = 0.42;
                float shY = 0.65;
                vec3 legPos = rotateAroundX(pos - vec3(0.0, hipY, 0.0), legAngle) + vec3(0.0, hipY, 0.0);
                legPos.y += max(0.0, side * cos(phase)) * blend * 0.055 * legMask;
                vec3 armPos = rotateAroundX(pos - vec3(0.0, shY, 0.0), armAngle) + vec3(0.0, shY, 0.0);
                pos = mix(pos, legPos, legMask);
                pos = mix(pos, armPos, armMask);
                nrm = mix(nrm, rotateAroundX(nrm, legAngle), legMask);
                nrm = mix(nrm, rotateAroundX(nrm, armAngle), armMask);
                float twist = sin(phase) * blend * 0.10 * smoothstep(0.42, 0.76, h);
                pos = rotateAroundY(pos, twist);
                nrm = rotateAroundY(nrm, twist);
            } else if (mode > 1.5) {
                // Ghost tattered cloak billow, gliding sway, and door-attack claw lunge
                float phase = uAnimParams.x;
                float moveBlend = uAnimParams.y;
                float attackPulse = uAnimParams.z;
                float h = clamp(pos.y / 1.23, 0.0, 1.0);
                float clothMask = pow(1.0 - h, 1.5);
                pos.z -= clothMask * moveBlend * 0.14;
                pos.x += sin(phase * 1.45 + h * 7.5 + pos.z * 5.0) * 0.055 * clothMask;
                pos.z += cos(phase * 1.15 + h * 6.0 + pos.x * 4.5) * 0.04 * clothMask;
                float armMask = smoothstep(0.15, 0.24, abs(pos.x)) * smoothstep(0.28, 0.42, h) * (1.0 - smoothstep(0.75, 0.88, h));
                pos.z += (0.08 * moveBlend + 0.13 * attackPulse) * armMask;
                pos.y += 0.07 * attackPulse * armMask;
                float breath = sin(phase * 0.9) * 0.018 * smoothstep(0.45, 0.82, h);
                pos.xz *= (1.0 + breath);
            }
            vWorld = (uModel * vec4(pos, 1.0)).xyz;
            vNormal = uNormalMat * nrm;
            vUv = aUv;
            vColor = aColor;
            vEmit = aEmit;
            gl_Position = uMvp * vec4(pos, 1.0);
        }
    """.trimIndent()

    val sceneFragment = """
        #version 300 es
        precision highp float;
        in vec3 vWorld;
        in vec3 vNormal;
        in vec2 vUv;
        in vec4 vColor;
        in float vEmit;
        uniform vec3 uLightDir;
        uniform vec3 uCameraPos;
        uniform vec4 uTint;
        uniform float uEmissiveBoost;
        uniform float uFlash;
        uniform float uSpecScale;
        uniform bool uUseTex;
        uniform sampler2D uTex;
        uniform vec4 uPointPositionPower[4];
        uniform vec3 uPointColor[4];
        uniform bool uShield;
        uniform bool uDecal;
        out vec4 fragColor;
        void main() {
            vec4 source = (uUseTex ? texture(uTex, vUv) : vec4(1.0)) * vColor * uTint;
            if (uDecal) source.a *= 1.0 - smoothstep(0.45, 0.50, length(vUv - vec2(0.5)));
            if (source.a < 0.005) discard;
            vec3 normal = normalize(vNormal);
            vec3 viewDelta = uCameraPos - vWorld;
            vec3 viewDir = viewDelta * inversesqrt(max(dot(viewDelta, viewDelta), 0.0001));
            float sky = clamp(normal.y * 0.5 + 0.5, 0.0, 1.0);
            vec3 ambient = mix(vec3(0.32, 0.29, 0.40), vec3(0.76, 0.78, 0.92), sky);
            float ndotl = max(dot(normal, uLightDir), 0.0);
            vec3 light = ambient + vec3(0.46, 0.49, 0.62) * ndotl;
            for (int i = 0; i < 4; i++) {
                vec3 delta = uPointPositionPower[i].xyz - vWorld;
                float d2 = max(0.01, dot(delta, delta));
                float diffuse = max(0.04, dot(normal, delta * inversesqrt(d2)));
                light += uPointColor[i] * uPointPositionPower[i].w * diffuse / (1.0 + d2 * 0.7);
            }
            vec3 halfDir = normalize(uLightDir + viewDir);
            float spec = pow(max(dot(normal, halfDir), 0.0), 20.0) * 0.14;
            float rimLight = pow(1.0 - clamp(dot(normal, viewDir), 0.0, 1.0), 3.0) * 0.18;
            vec3 color = source.rgb * (light + vEmit * 0.85 + uEmissiveBoost) + vec3(0.65, 0.76, 1.0) * (spec * uSpecScale + rimLight * mix(0.45, 1.0, uSpecScale));
            if (uShield) {
                float shieldRim = pow(1.0 - abs(dot(normal, viewDir)), 2.0);
                color += source.rgb * shieldRim * 0.85;
                source.a *= 0.28 + shieldRim * 0.72;
            }
            if (uFlash > 0.001) {
                color += vec3(0.58, 0.14, 0.22) * uFlash;
            }
            float fog = smoothstep(16.0, 54.0, length(viewDelta));
            fragColor = vec4(mix(color, vec3(0.066, 0.057, 0.100), fog), source.a);
        }
    """.trimIndent()
}
