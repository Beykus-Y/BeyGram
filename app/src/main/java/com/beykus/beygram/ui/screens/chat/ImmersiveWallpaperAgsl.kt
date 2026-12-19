package com.beykus.beygram.ui.screens.chat

// Analytic fields: no textures, scene capture, multi-pass blur or device sensors.
private const val IMMERSIVE_UNIFORMS = """
uniform float2 extent;
uniform float time;
uniform float strength;
uniform float oled;
layout(color) uniform half4 topColor;
layout(color) uniform half4 midColor;
layout(color) uniform half4 lowColor;
layout(color) uniform half4 lightColor;
layout(color) uniform half4 edgeColor;

half3 backdrop(float y) {
    half3 base = mix(topColor.rgb, midColor.rgb, smoothstep(0.0, 0.62, y));
    return mix(base, lowColor.rgb, smoothstep(0.55, 1.0, y));
}
"""

internal const val PRISM_AGSL = IMMERSIVE_UNIFORMS + """
// Nested superelliptical slabs, viewed at an oblique angle. Edge vectors remain coherent
// across frames; two thin color separations and a moving grazing light provide the depth cue.
float bezel(float2 p, float2 axes) {
    float2 s = p / axes;
    float yy = s.y*s.y;
    return s.x*s.x + yy*yy - 1.0;
}

half4 main(float2 pixel) {
    float2 uv = pixel / extent;
    float2 p = (pixel - 0.5*extent) / min(extent.x, extent.y);
    float t = time;
    float2 xform = float2(0.82*p.x+0.57*p.y, -0.57*p.x+0.82*p.y);
    float2 a = xform - float2(-0.15+0.10*sin(1.31*t),-0.30+0.04*sin(1.7*t));
    float2 b = xform - float2(0.23+0.07*cos(0.98*t),0.40+0.055*sin(1.12*t));
    a.x += a.y*(0.14+0.16*sin(t));
    b.x -= b.y*(0.21+0.09*cos(1.3*t));
    float d = bezel(a,float2(0.36,0.57));
    float back = bezel(b,float2(0.35,0.51));
    float face = 1.0 - smoothstep(-0.27,0.0,d);
    float rear = 1.0 - smoothstep(-0.34,0.0,back);
    float shine = 0.24+0.76*(0.5+0.5*sin(5.3*a.y+4.0*a.x-2.25*t));
    float graze = smoothstep(0.10,0.64,abs(a.x-0.44*a.y));
    float rim = (1.0-smoothstep(0.006,0.086,abs(d))) * shine * (0.32+0.68*graze);
    float refractRim = (1.0-smoothstep(0.008,0.12,abs(d+0.09))) * (1.0-0.52*shine);
    float backRim = (1.0-smoothstep(0.007,0.11,abs(back))) * (0.20+0.61*shine);
    float seam = face * (1.0-smoothstep(0.002,0.066,abs(back-0.026))) *
        smoothstep(-0.2,0.35,a.y-0.35*a.x);
    float refraction = face * (0.33 + 0.44 * smoothstep(-0.5,0.33,a.y-0.52*a.x));
    float caustic = face * (1.0-smoothstep(0.045,0.30,abs(a.x+0.4*a.y+0.095*sin(4.0*a.y-t))));
    float influence = strength * (1.0-0.64*oled);
    half3 base = backdrop(uv.y);
    half3 deepColor = mix(lowColor.rgb, edgeColor.rgb, 0.30);
    half3 refractedColor = mix(edgeColor.rgb, half3(edgeColor.g,edgeColor.b,lightColor.b), 0.40);
    half3 rgb = mix(base, deepColor, half(influence * 0.75 * rear));
    rgb = mix(rgb, edgeColor.rgb, half(influence * (0.56*refraction+0.33*refractRim)));
    rgb = mix(rgb, refractedColor, half(influence * (0.37*caustic+0.66*backRim)));
    rgb = mix(rgb, lightColor.rgb, half(influence * (0.70*rim+0.28*seam)));
    return half4(rgb,1.0);
}
"""

internal const val DEEP_FIELD_AGSL = IMMERSIVE_UNIFORMS + """
float hash(float2 i) {
    float3 q = fract(i.xyx * float3(0.1031,0.11369,0.13787));
    q += dot(q, q.yzx + 19.19);
    return fract((q.x+q.y)*q.z);
}

float field(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f*f*(3.0-2.0*f);
    return mix(mix(hash(i),hash(i+float2(1.0,0.0)),f.x),
               mix(hash(i+float2(0.0,1.0)),hash(i+float2(1.0,1.0)),f.x),f.y);
}

// A 2D layer's offset comes from its depth, and each mote brightens gently without flashing.
float motes(float2 p, float t, float cutoff, float radius) {
    float2 cell = floor(p);
    float s = hash(cell);
    float phase = hash(cell + float2(13.7,2.1));
    float2 center = 0.22 + 0.56*float2(hash(cell + 0.77), hash(cell + 2.8));
    center += 0.05*sin(float2(t + 7.2*s, -0.82*t + 13.0*phase));
    float2 q = fract(p) - center;
    float d = dot(q,q);
    float halo = 1.0 - smoothstep(0.0, radius*radius*3.0, d);
    float bead = 1.0 - smoothstep(0.0, radius*radius*0.24, d);
    return step(cutoff,s) * (0.63+0.18*sin(1.1*t + 18.0*phase)) * (0.39*halo+0.61*bead);
}

half4 main(float2 pixel) {
    float2 uv = pixel / extent;
    float2 p = (pixel - 0.5*extent) / min(extent.x, extent.y);
    float t = time;
    float2 q = float2(0.88*p.x + 0.47*p.y, -0.47*p.x + 0.88*p.y);
    float spine = q.x + 0.21*sin(2.4*q.y + 0.85*t);
    float n = field(q*3.1 + float2(-0.28*t,0.17*t));
    float flecks = field(q*8.6 + float2(0.28*t,-0.42*t));
    float gas = smoothstep(0.21,0.80, 0.72*n + 0.28*flecks) *
        (1.0-smoothstep(0.18,0.68,abs(spine)));
    float filaments = smoothstep(0.43,0.75,n) * (1.0-smoothstep(0.015,0.13,abs(spine+0.16*(flecks-0.5))));
    float far = motes(p*22.0 + float2(0.48*t,-0.68*t),t,0.75,0.083);
    float paper = smoothstep(0.32,0.80, dot(float3(topColor.rgb),float3(0.21,0.72,0.07)));
    float near = motes(p*9.5 + float2(-0.64*t,-1.34*t),t,0.84+0.055*paper,0.15-0.035*paper);
    float influence = strength * (1.0-0.67*oled);
    half3 rgb = mix(backdrop(uv.y),edgeColor.rgb,half(influence * (gas*0.78+far*0.46)));
    rgb = mix(rgb,lightColor.rgb,half(influence * (filaments*0.40+near*(0.69-0.14*paper))));
    return half4(rgb,1.0);
}
"""
