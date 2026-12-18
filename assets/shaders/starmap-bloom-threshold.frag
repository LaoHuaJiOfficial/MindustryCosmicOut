uniform sampler2D u_texture;
uniform vec2 u_threshold;

varying vec2 v_texCoords;

void main(){
    vec3 color = texture2D(u_texture, v_texCoords).rgb;
    gl_FragColor = vec4(max(color - vec3(u_threshold.x), vec3(0.0)) * u_threshold.y, 0.0);
}
