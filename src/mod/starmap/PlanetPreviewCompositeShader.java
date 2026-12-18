package mod.starmap;

import arc.graphics.gl.Shader;
import mindustry.graphics.Shaders;

import static mindustry.Vars.tree;

public class PlanetPreviewCompositeShader extends Shader {
    public int texSize = 1;
    public float cropMinX = 0f;
    public float cropMinY = 0f;
    public float cropSizeX = 1f;
    public float cropSizeY = 1f;
    public float bloomEnabled = 1f;

    public PlanetPreviewCompositeShader() {
        super(Shaders.getShaderFi("screenspace.vert"), tree.get("shaders/starmap-planet-composite.frag"));
    }

    @Override
    public void apply() {
        setUniformi("u_texture", 0);
        setUniformi("u_bloomTexture", 1);
        setUniformf("u_texsize", texSize, texSize);
        setUniformf("u_cropMin", cropMinX, cropMinY);
        setUniformf("u_cropSize", cropSizeX, cropSizeY);
        setUniformf("u_bloomEnabled", bloomEnabled);
    }
}
