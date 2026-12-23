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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class PhotoTest {

  static byte[] jpeg(final int w, final int h) throws Exception {
    final BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    final var g = img.createGraphics();
    g.setColor(new Color(200, 120, 80));
    g.fillRect(0, 0, w, h);
    g.dispose();
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(img, "jpg", out);
    return out.toByteArray();
  }

  @Test
  void aPhotoBecomesASquarePngAndRoundWhereTheStyleSaysSo() throws Exception {
    final byte[] square = Photo.prepare(jpeg(800, 500));
    final BufferedImage out = ImageIO.read(new ByteArrayInputStream(square));
    assertThat(out.getWidth()).isEqualTo(Photo.SIDE);
    assertThat(out.getHeight()).isEqualTo(Photo.SIDE);
    assertThat(out.getRGB(0, 0) >>> 24).isEqualTo(255);
    final BufferedImage round =
        ImageIO.read(
            new ByteArrayInputStream(Photo.shaped(square, Style.find("classic").orElseThrow())));
    assertThat(round.getRGB(0, 0) >>> 24).isZero();
    assertThat(round.getRGB(Photo.SIDE / 2, Photo.SIDE / 2) >>> 24).isEqualTo(255);
    assertThat(Photo.shaped(square, Style.find("executive").orElseThrow())).isSameAs(square);
    final byte[] none = new byte[0];
    assertThat(Photo.shaped(none, Style.find("classic").orElseThrow())).isSameAs(none);
    assertThat(Photo.prepare(jpeg(300, 900))).isNotEmpty();
  }

  @Test
  void whatIsNotAnImageOrIsTooBigIsRefused() {
    assertThatThrownBy(
            () -> Photo.prepare("not a picture".getBytes(java.nio.charset.StandardCharsets.UTF_8)))
        .isInstanceOf(Photo.Unusable.class)
        .hasMessageContaining("could not be read");
    assertThatThrownBy(() -> Photo.prepare(new byte[5_000_001]))
        .isInstanceOf(Photo.Unusable.class)
        .hasMessageContaining("too big");
  }
}
