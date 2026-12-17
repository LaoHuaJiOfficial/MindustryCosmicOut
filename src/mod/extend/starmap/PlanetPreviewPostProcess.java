package mod.extend.starmap;



import arc.graphics.Color;

import arc.graphics.g2d.Draw;

import arc.graphics.gl.FrameBuffer;



public class PlanetPreviewPostProcess {

    public static final PlanetPreviewFadeShader fadeShader = new PlanetPreviewFadeShader();



    public static boolean enabled(float fadeStartRadius, float fadeEndRadius) {

        return fadeEndRadius > fadeStartRadius;

    }



    public static FrameBuffer apply(FrameBuffer source, float fadeStartRadius, float fadeEndRadius) {

        if (!enabled(fadeStartRadius, fadeEndRadius)) return source;



        int size = source.getWidth();

        FrameBuffer dest = new FrameBuffer(size, size);

        Draw.flush();



        dest.begin(Color.clear);

        fadeShader.texSize = size;

        fadeShader.fadeStart = fadeStartRadius;

        fadeShader.fadeEnd = fadeEndRadius;

        source.blit(fadeShader);

        dest.end();

        Draw.flush();



        source.dispose();

        return dest;

    }

}

