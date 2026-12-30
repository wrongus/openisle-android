package org.openisle.temple;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import org.openisle.format.ModelArchive.Texture;

/** Paints words and pictures onto square textures that will be stretched over a surface of another shape. */
final class Page {
    static final int SIZE = 1024;
    private static final Color INK = new Color(0x3A2208);
    final String title;
    final List<String> lines;
    float at;                                      // how far down it has been read, in page units
    private float longest;                         // how far down there is to go
    private final float wide, tall = 1000;

    Page(String title, List<String> lines, float aspect) {
        this.title = title;
        this.lines = lines;
        wide = tall * aspect;
    }

    /** Moves the page. Returns false if there is no more that way. */
    boolean scroll(float by) {
        float v = Math.max(0, Math.min(longest, at + by));
        if (v == at) return false;
        at = v;
        return true;
    }

    Texture paint(BufferedImage paper) {
        BufferedImage im = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = pen(im);
        if (paper != null) g.drawImage(paper, 0, 0, SIZE, SIZE, null);
        else { g.setColor(new Color(0xB98B4E)); g.fillRect(0, 0, SIZE, SIZE); }
        g.scale(SIZE / wide, SIZE / tall);
        g.setColor(INK);
        float m = wide * 0.09f, y = 95;
        Font head = new Font(Font.SERIF, Font.BOLD, 54), body = new Font(Font.SERIF, Font.BOLD, 33);
        while (head.getSize() > 20 && g.getFontMetrics(head).stringWidth(title) > wide - 2 * m) head = head.deriveFont(head.getSize() - 2f);
        g.setFont(head);
        g.drawString(title, (wide - g.getFontMetrics().stringWidth(title)) / 2, y);
        g.setStroke(new BasicStroke(2));
        g.drawLine((int) m, (int) y + 22, (int) (wide - m), (int) y + 22);
        g.setFont(body);
        g.clipRect(0, 126, (int) wide, 814);
        y = 170 - at;
        for (String s : lines) {
            for (String l : wrap(s, g.getFontMetrics(), wide - 2 * m)) {
                if (y > 90 && y < 1000) g.drawString(l, m, y);
                y += 41;
            }
            y += 9;
        }
        longest = Math.max(0, y + at - 940);
        g.setClip(null);
        if (longest > 0) {                         // where we are in a long scroll
            g.setColor(new Color(58, 34, 8, 70));
            g.fillRoundRect((int) (wide - m * 0.55f), 140, 7, 780, 7, 7);
            g.setColor(new Color(58, 34, 8, 190));
            g.fillRoundRect((int) (wide - m * 0.55f), (int) (140 + 700 * at / longest), 7, 80, 7, 7);
        }
        return texture(im);
    }

    static List<String> wrap(String s, FontMetrics f, float width) {
        List<String> out = new ArrayList<>();
        for (String para : s.split("\n", -1)) {
            String line = "";
            for (String w : para.split(" ")) {
                String longer = line.isEmpty() ? w : line + " " + w;
                if (f.stringWidth(longer) > width && !line.isEmpty()) { out.add(line); line = w; } else line = longer;
            }
            out.add(line);
        }
        return out;
    }

    /** One line of dark lettering on nothing, for signs. */
    static Texture sign(String s, float aspect) {
        BufferedImage im = new BufferedImage(512, 512, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = pen(im);
        float w = 100 * aspect;
        g.scale(512 / w, 5.12);
        Font f = new Font(Font.SERIF, Font.BOLD, 70);
        while (f.getSize() > 10 && g.getFontMetrics(f).stringWidth(s) > w * 0.94) f = f.deriveFont(f.getSize() - 2f);
        g.setFont(f);
        g.setColor(INK);
        g.drawString(s, (w - g.getFontMetrics().stringWidth(s)) / 2, 50 + f.getSize() * 0.33f);
        return texture(im);
    }

    /** A saved picture, or a card with a few words when there is none. */
    static Texture picture(BufferedImage picture, String words, float aspect) {
        BufferedImage im = new BufferedImage(512, 512, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = pen(im);
        g.setColor(new Color(0x2A2118));
        g.fillRect(0, 0, 512, 512);
        if (picture != null) g.drawImage(picture, 0, 0, 512, 512, null);
        float w = 512 * aspect;
        g.scale(1 / aspect, 1);
        g.setFont(new Font(Font.SERIF, Font.BOLD, picture == null ? 54 : 34));
        List<String> l = wrap(words, g.getFontMetrics(), w * 0.88f);
        int step = g.getFontMetrics().getHeight();
        float y = picture == null ? 256 - l.size() * step / 2f + step * 0.7f : 500 - (l.size() - 1) * step;
        if (picture != null && !words.isEmpty()) {
            g.setColor(new Color(0, 0, 0, 120));
            g.fillRect(0, (int) (y - step), (int) w, 512);
        }
        for (String s : l) {
            float x = (w - g.getFontMetrics().stringWidth(s)) / 2;
            g.setColor(Color.BLACK);
            g.drawString(s, x + 2, y + 2);
            g.setColor(new Color(0xE8C97A));
            g.drawString(s, x, y);
            y += step;
        }
        return texture(im);
    }

    private static Graphics2D pen(BufferedImage im) {
        Graphics2D g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        return g;
    }

    static Texture texture(BufferedImage im) {
        return new Texture(im.getWidth(), im.getRGB(0, 0, im.getWidth(), im.getHeight(), null, 0, im.getWidth()));
    }
}
