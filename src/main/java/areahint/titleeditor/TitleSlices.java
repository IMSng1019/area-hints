package areahint.titleeditor;

import areahint.font.TitleFont;
import areahint.font.TitleFont.Glyph;
import areahint.titleeditor.TitleAnimation.Pose;
import areahint.titleeditor.TitleLayout.Painter;
import areahint.titleeditor.TitleProject.Layer;

/** 一次提交整张原稿，九块共享相邻边界和图集页，揭示窗口只改变采样范围。 */
final class TitleSlices {
    private TitleSlices() {}

    // 更换成小原稿时按比例收回两端，至少留一个采样像素给中心。
    private static int[] cuts(int source, int samples, int first, int last) {
        float ratio = Math.min(samples / (float) source, (samples - 1f) / Math.max(1, first + last));
        int a = Math.round(first * ratio), b = Math.min(samples - 1 - a, Math.round(last * ratio));
        return new int[]{0, a, samples - b, samples};
    }

    static void draw(Painter painter, Layer layer, Glyph sprite, Pose pose,
                     float left, float top, float w, float h, float factor) {
        int[] border = layer.format.backdrop.slice;
        int[] u = cuts(layer.art.width, sprite.width, border[0], border[2]);
        int[] v = cuts(layer.art.height, sprite.height, border[1], border[3]);
        // 目标比两端之和还小时，四个角使用同一收缩率，避免翻转和变形。
        float sx = layer.art.width / (float) sprite.width, sy = layer.art.height / (float) sprite.height;
        float scale = layer.scale * factor;
        if (u[1] + sprite.width > u[2]) scale = Math.min(scale, w / ((u[1] + sprite.width - u[2]) * sx));
        if (v[1] + sprite.height > v[2]) scale = Math.min(scale, h / ((v[1] + sprite.height - v[2]) * sy));
        float[] x = {0, u[1] * sx * scale, w - (sprite.width - u[2]) * sx * scale, w};
        float[] y = {0, v[1] * sy * scale, h - (sprite.height - v[2]) * sy * scale, h};
        for (int i = 0; i < 3; i++) {
            float a = Math.max(x[i], w * pose.inset), b = Math.min(x[i + 1], w * pose.right());
            if (b <= a || u[i + 1] == u[i]) continue;
            float ratio = (u[i + 1] - u[i]) / (x[i + 1] - x[i]);
            int from = Math.min(u[i + 1] - 1, u[i] + (int) Math.floor((a - x[i]) * ratio));
            int to = Math.min(u[i + 1], u[i] + (int) Math.ceil((b - x[i]) * ratio));
            for (int j = 0; j < 3; j++) {
                if (y[j + 1] <= y[j]) continue;
                Glyph tile = sprite.region(from, v[j], Math.max(1, to - from), v[j + 1] - v[j], false);
                if (tile == null) continue;
                paint(painter, tile, left + a, top + y[j], b - a, y[j + 1] - y[j], pose.alpha);
            }
        }
    }

    static void paint(Painter painter, Glyph sprite, float x, float y, float w, float h, float alpha) {
        float sx = w / sprite.width, sy = h / sprite.height;
        if (sx != sy) painter.begin(x, y, 0, sy / sx);
        try {
            painter.sprite(sprite, x, y, sx * TitleFont.SCALE, alpha, false);
        } finally {
            if (sx != sy) painter.end();
        }
    }
}
