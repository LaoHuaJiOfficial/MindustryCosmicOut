package mod.extend.starmap;



import arc.graphics.gl.Shader;

import mindustry.graphics.Shaders;



import static mindustry.Vars.tree;



public class PlanetPreviewFadeShader extends Shader {

    public float fadeStart = 1f;

    public float fadeEnd = 1f;

    public int texSize = 1;



    public PlanetPreviewFadeShader() {

        super(Shaders.getShaderFi("screenspace.vert"), tree.get("shaders/starmap-planet-fade.frag"));

    }



    @Override

    public void apply() {

        setUniformf("u_texsize", texSize, texSize);

        setUniformf("u_fadeStart", fadeStart);

        setUniformf("u_fadeEnd", fadeEnd);

    }

}

