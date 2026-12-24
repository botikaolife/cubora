package com.mcserver.discordbot.community;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class WelcomePictureTest {

    @Test
    void drawsEveryStyleWithoutInstalledFonts() throws IOException {
        for (String style : WelcomePicture.STYLES) {
            byte[] png = WelcomePicture.png(style, "Welcome!", "Árvíztűrő Ügyes 😀 and a very very long name indeed", "Server #12",
                    new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), null);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            assertEquals(WelcomePicture.WIDTH, image.getWidth());
            assertEquals(WelcomePicture.HEIGHT, image.getHeight());
        }
    }

    @Test
    void unknownCharactersAreLeftOut() {
        assertEquals("ŐZ 7", PixelFont.drawable("őz 😀 7"));
        assertEquals("", PixelFont.drawable("😀"));
    }
}
