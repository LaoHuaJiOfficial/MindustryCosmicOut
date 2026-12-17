#define HIGHP

uniform sampler2D u_texture;
uniform vec2 u_texsize;
uniform float u_fadeStart;
uniform float u_fadeEnd;

varying vec2 v_texCoords;

float sampleAlpha(vec2 uv){
    return texture2D(u_texture, uv).a;
}

void main(){
    vec4 c = texture2D(u_texture, v_texCoords);

    if(c.a <= 0.001){
        gl_FragColor = vec4(0.0);
        return;
    }

    float dist = length(v_texCoords - vec2(0.5)) * 2.0;

    if(c.a < 0.6 && dist > 0.4){
        vec2 px = 1.0 / u_texsize;
        float neighborA = sampleAlpha(v_texCoords + vec2(px.x, 0.0))
                + sampleAlpha(v_texCoords + vec2(-px.x, 0.0))
                + sampleAlpha(v_texCoords + vec2(0.0, px.y))
                + sampleAlpha(v_texCoords + vec2(0.0, -px.y));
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

    if(u_fadeEnd > u_fadeStart){
        float fade = 1.0;
        if(dist >= u_fadeEnd){
            fade = 0.0;
        }else if(dist > u_fadeStart){
            fade = 1.0 - (dist - u_fadeStart) / (u_fadeEnd - u_fadeStart);
        }
        c.a *= fade;
    }

    gl_FragColor = c;
}
