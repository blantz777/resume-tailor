/*
 * Copyright (C) 2026 Brian Lantz
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */
package net.blantz.resumetailor;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * A headshot made ready for a resume: cut square from the middle and scaled down, as a PNG; {@link
 * #shaped} makes it round for the styles that want that. Kept in memory with the work and never
 * written to disk.
 */
final class Photo {

  /** The photo could not be used, as a sentence for the page. */
  static final class Unusable extends Exception {
    private static final long serialVersionUID = 1L;

    Unusable(final String message) {
      super(message);
    }

    Unusable(final String message, final Throwable cause) {
      super(message, cause);
    }
  }

  static final int SIDE = 360;
  private static final int MOST_BYTES = 5_000_000;

  private Photo() {}

  /**
   * Makes a headshot.
   *
   * @param bytes the uploaded image (JPEG, PNG or GIF)
   * @return the square PNG
   * @throws Unusable if it is too big or is not an image
   */
  static byte[] prepare(final byte[] bytes) throws Unusable {
    if (bytes.length > MOST_BYTES) {
      throw new Unusable("That photo is too big; use one under 5 MB.");
    }
    final BufferedImage source;
    try {
      source = ImageIO.read(new ByteArrayInputStream(bytes));
    } catch (IOException e) {
      throw new Unusable("That photo could not be read; use a JPEG or PNG.", e);
    }
    if (source == null) {
      throw new Unusable("That photo could not be read; use a JPEG or PNG.");
    }
    final int square = Math.min(source.getWidth(), source.getHeight());
    final int x = (source.getWidth() - square) / 2;
    final int y = (source.getHeight() - square) / 4;
    final BufferedImage out = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_ARGB);
    final var g = out.createGraphics();
    g.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    g.setColor(Color.WHITE);
    g.fillRect(0, 0, SIDE, SIDE);
    g.drawImage(source.getSubimage(x, y, square, square), 0, 0, SIDE, SIDE, null);
    g.dispose();
    return png(out);
  }

  /**
   * The photo as a style wants it.
   *
   * @param square the prepared square PNG
   * @param style the style it goes in
   * @return the same, or masked to a circle with clear corners
   */
  static byte[] shaped(final byte[] square, final Style style) {
    if (square.length == 0 || style.photoSquare()) {
      return square;
    }
    try {
      final BufferedImage in = ImageIO.read(new ByteArrayInputStream(square));
      final BufferedImage out = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_ARGB);
      final var g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setClip(new Ellipse2D.Double(0, 0, SIDE, SIDE));
      g.drawImage(in, 0, 0, null);
      g.dispose();
      return png(out);
    } catch (IOException | Unusable e) {
      throw new IllegalStateException(e);
    }
  }

  private static byte[] png(final BufferedImage image) throws Unusable {
    try (ByteArrayOutputStream png = new ByteArrayOutputStream()) {
      ImageIO.write(image, "png", png);
      return png.toByteArray();
    } catch (IOException e) {
      throw new Unusable("That photo could not be used.", e);
    }
  }
}
