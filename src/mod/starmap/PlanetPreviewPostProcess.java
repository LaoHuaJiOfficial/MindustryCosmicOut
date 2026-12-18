package mod.starmap;

import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.g2d.Draw;
import arc.graphics.gl.FrameBuffer;
import arc.math.Mathf;
import arc.util.ScreenUtils;
import arc.util.Nullable;

import java.nio.ByteBuffer;

public class PlanetPreviewPostProcess {
    private static final int alphaThreshold = 2;
    private static @Nullable PlanetPreviewCompositeShader compositeShader;

    private static PlanetPreviewCompositeShader shader() {
        if (compositeShader == null) {
            compositeShader = new PlanetPreviewCompositeShader();
        }
        return compositeShader;
    }

    public static FrameBuffer apply(FrameBuffer source, @Nullable FrameBuffer bloomBuffer, int renderSize) {
        int size = renderSize;
        FrameBuffer dest = null;
        boolean destActive = false;
        boolean success = false;

        try {
            Draw.flush();
            float[] crop = findEffectiveCrop(source, bloomBuffer);

            dest = new FrameBuffer(size, size);
            dest.begin(Color.clear);
            destActive = true;

            PlanetPreviewCompositeShader shader = shader();
            shader.texSize = source.getWidth();
            shader.cropMinX = crop[0];
            shader.cropMinY = crop[1];
            shader.cropSizeX = crop[2];
            shader.cropSizeY = crop[3];
            shader.bloomEnabled = bloomBuffer != null ? 1f : 0f;
            if (bloomBuffer != null) {
                bloomBuffer.getTexture().bind(1);
            }
            source.blit(shader);

            dest.end();
            destActive = false;
            Draw.flush();

            success = true;
            return dest;
        } finally {
            if (!success && dest != null) {
                if (destActive) {
                    try {
                        dest.end();
                    } catch (Throwable ignored) {
                    }
                }
                dest.dispose();
            }
            source.dispose();
        }
    }

    private static float[] findEffectiveCrop(FrameBuffer source, @Nullable FrameBuffer bloomBuffer) {
        int width = source.getWidth();
        int height = source.getHeight();
        int minX = width, minY = height, maxX = -1, maxY = -1;
        Pixmap pixmap = null;

        try {
            source.begin();
            try {
                pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, width, height);
            } finally {
                source.end();
            }

            ByteBuffer pixels = pixmap.getPixels();
            for (int y = 0; y < height; y++) {
                int row = y * width * 4 + 3;
                for (int x = 0; x < width; x++) {
                    if ((pixels.get(row + x * 4) & 0xFF) > alphaThreshold) {
                        if (x < minX) minX = x;
                        if (x > maxX) maxX = x;
                        if (y < minY) minY = y;
                        if (y > maxY) maxY = y;
                    }
                }
            }
        } finally {
            if (pixmap != null) pixmap.dispose();
        }

        if (bloomBuffer != null) {
            int bloomWidth = bloomBuffer.getWidth();
            int bloomHeight = bloomBuffer.getHeight();
            Pixmap bloomPixmap = null;
            try {
                bloomBuffer.begin();
                try {
                    bloomPixmap = ScreenUtils.getFrameBufferPixmap(0, 0, bloomWidth, bloomHeight);
                } finally {
                    bloomBuffer.end();
                }

                ByteBuffer pixels = bloomPixmap.getPixels();
                int bMinX = bloomWidth, bMinY = bloomHeight, bMaxX = -1, bMaxY = -1;
                for (int y = 0; y < bloomHeight; y++) {
                    for (int x = 0; x < bloomWidth; x++) {
                        int offset = (y * bloomWidth + x) * 4;
                        int brightness = Math.max(pixels.get(offset) & 0xFF,
                                Math.max(pixels.get(offset + 1) & 0xFF, pixels.get(offset + 2) & 0xFF));
                        if (brightness > alphaThreshold) {
                            if (x < bMinX) bMinX = x;
                            if (x > bMaxX) bMaxX = x;
                            if (y < bMinY) bMinY = y;
                            if (y > bMaxY) bMaxY = y;
                        }
                    }
                }

                if (bMaxX >= bMinX && bMaxY >= bMinY) {
                    int bx0 = Mathf.clamp((int)Math.floor(bMinX * (float)width / bloomWidth), 0, width - 1);
                    int bx1 = Mathf.clamp((int)Math.ceil((bMaxX + 1) * (float)width / bloomWidth) - 1, 0, width - 1);
                    int by0 = Mathf.clamp((int)Math.floor(bMinY * (float)height / bloomHeight), 0, height - 1);
                    int by1 = Mathf.clamp((int)Math.ceil((bMaxY + 1) * (float)height / bloomHeight) - 1, 0, height - 1);
                    minX = Math.min(minX, bx0);
                    maxX = Math.max(maxX, bx1);
                    minY = Math.min(minY, by0);
                    maxY = Math.max(maxY, by1);
                }
            } finally {
                if (bloomPixmap != null) bloomPixmap.dispose();
            }
        }

        if (maxX < minX || maxY < minY) {
            return new float[]{0f, 0f, 1f, 1f};
        }

        float centerX = width * 0.5f;
        float centerY = height * 0.5f;
        float half = Math.max(
                Math.max(centerX - minX, maxX + 1f - centerX),
                Math.max(centerY - minY, maxY + 1f - centerY)
        );
        float maxSide = Math.min(width, height);
        float side = Math.min(maxSide, half * 2f + 2f);

        return new float[]{
                (centerX - side * 0.5f) / width,
                (centerY - side * 0.5f) / height,
                side / width,
                side / height
        };
    }
}
