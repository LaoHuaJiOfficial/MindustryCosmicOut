#define HIGHP
uniform sampler2D u_texture;
uniform sampler2D u_bloomTexture;
uniform vec2 u_texsize;
uniform vec2 u_cropMin;
uniform vec2 u_cropSize;
uniform float u_bloomEnabled;

varying vec2 v_texCoords;

bool inBounds(vec2 uv){
    return uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0;
}

float sampleAlpha(vec2 uv){
    if(!inBounds(uv)) return 0.0;
    return texture2D(u_texture, uv).a;
}

vec4 sampleColor(vec2 uv){
    if(!inBounds(uv)) return vec4(0.0);
    return texture2D(u_texture, uv);
}

vec3 sampleBloom(vec2 uv){
    if(u_bloomEnabled <= 0.0 || !inBounds(uv)) return vec3(0.0);
    return texture2D(u_bloomTexture, uv).rgb;
}

void main(){
    vec2 src = u_cropMin + v_texCoords * u_cropSize;
    vec4 scene = sampleColor(src);
    vec3 glow = sampleBloom(src);

    float glowAlpha = clamp(max(glow.r, max(glow.g, glow.b)), 0.0, 1.0);
    vec4 c = vec4(scene.rgb + glow, min(1.0, scene.a + glowAlpha * (1.0 - scene.a)));

    if(c.a <= 0.001){
        gl_FragColor = vec4(0.0);
        return;
    }

    float dist = length(v_texCoords - vec2(0.5)) * 2.0;

    if(c.a < 0.6 && dist > 0.4){
        vec2 px = 1.0 / u_texsize;
        float neighborA = sampleAlpha(src + vec2(px.x, 0.0))
                + sampleAlpha(src + vec2(-px.x, 0.0))
                + sampleAlpha(src + vec2(0.0, px.y))
                + sampleAlpha(src + vec2(0.0, -px.y));
        neighborA *= 0.25;

        if(neighborA < 0.2){
            float maxC = max(c.r, max(c.g, c.b));
            float density = maxC / c.a;
            if(density < 0.15){
                c.a *= smoothstep(0.0, 0.15, density);
            }
        }
    }

    if(c.a <= 0.004){
        gl_FragColor = vec4(0.0);
        return;
    }

    vec3 straight = c.rgb / max(c.a, 0.0001);
    gl_FragColor = vec4(straight, clamp(c.a, 0.0, 1.0));
}
