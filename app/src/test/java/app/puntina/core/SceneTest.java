package app.puntina.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class SceneTest {
    private static int at(Scene s, float x, float y) {
        return Math.min(s.rows - 1, (int) (y * s.cols / Scene.ASPECT)) * s.cols + (int) (x * s.cols);
    }

    @Test
    public void drawsAtEverySizeWithOnlyPrintableCharacters() {
        for (int cols : new int[] {1, 20, 65, 99, 131, 145}) {
            Scene scene = new Scene(cols);
            Deck deck = new Deck();
            for (int f = 0; f < 60; f++) {
                deck.step(0.05f, f < 40, f / 60f);
                scene.draw(deck);
                for (byte g : scene.glyph) assertTrue(g >= 32 && g < 127);
            }
        }
    }

    @Test
    public void onlyTheRecordTurnsWhileTheRoomStaysStill() {
        Scene scene = new Scene(130);
        Deck deck = new Deck();
        deck.settle(true, 0.3f);
        scene.draw(deck);
        int[] before = scene.paper.clone();
        deck.step(0.2f, true, 0.3f);
        scene.draw(deck);
        assertFalse(Arrays.equals(before, scene.paper));
        for (float x = 0.02f; x < 0.7f; x += 0.05f) assertEquals(before[at(scene, x, 0.05f)], scene.paper[at(scene, x, 0.05f)]);
        for (float x = 0.02f; x < 0.9f; x += 0.05f) assertEquals(before[at(scene, x, 0.63f)], scene.paper[at(scene, x, 0.63f)]);
    }

    @Test
    public void wholeRecordIsInView() {
        Scene scene = new Scene(145);
        scene.setCover(plain(0xFFFFFF));
        scene.draw(new Deck());
        int left = 0, right = 0, top = 0, bottom = 0;
        for (int i = 0; i < scene.paper.length; i++) {
            boolean amber = (scene.paper[i] >> 16 & 255) > 60 && (scene.paper[i] & 255) < 30;
            if (!amber) continue;
            if (i % scene.cols < 2) left++;
            if (i % scene.cols > scene.cols - 3) right++;
            if (i / scene.cols < 2) top++;
            if (i / scene.cols > scene.rows - 3) bottom++;
        }
        assertEquals(0, left + right + top + bottom);
    }

    @Test
    public void coverIsOnTheLabelAndOnTheSleeve() {
        Scene scene = new Scene(150);
        int[] px = new int[100 * 100];
        for (int i = 0; i < px.length; i++) px[i] = i % 100 < 50 ? 0xFF0000FF : 0xFFFFFFFF;
        scene.setCover(new Cover(px, 100, 100));
        scene.draw(new Deck()); // not turned yet
        for (float[] p : new float[][] {{0.45f, 0.40f, 0.60f, 0.40f}, {0.12f, 0.20f, 0.33f, 0.20f}}) {
            int left = scene.paper[at(scene, p[0], p[1])], right = scene.paper[at(scene, p[2], p[3])];
            assertTrue((left & 255) > 2 * (left >> 16 & 255));
            assertTrue((right >> 16 & 255) > 100);
        }
    }

    @Test
    public void takesCoversOfAnyShape() {
        Scene scene = new Scene(130);
        for (int[] wh : new int[][] {{1, 1}, {3, 500}, {640, 360}, {300, 300}, {87, 89}}) {
            int[] px = new int[wh[0] * wh[1]];
            Arrays.fill(px, 0xFF336699);
            scene.setCover(new Cover(px, wh[0], wh[1]));
            scene.draw(new Deck());
        }
        scene.setCover(Cover.generated(null));
    }

    @Test
    public void sameTitleGetsTheSameSleeve() {
        assertTrue(Arrays.equals(Cover.generated("Azzurro").r, Cover.generated("Azzurro").r));
        assertFalse(Arrays.equals(Cover.generated("Azzurro").r, Cover.generated("Volare").r));
    }

    @Test
    public void deckStartsFollowsTheSongAndComesToRest() {
        Deck deck = new Deck();
        assertTrue(deck.still());
        for (int i = 0; i < 300; i++) deck.step(1 / 30f, true, 0.5f);
        assertEquals(1, deck.travel(), 1e-4);
        assertEquals(0.5f, deck.groove(), 1e-2);
        assertFalse(deck.still());
        for (int i = 0; i < 300; i++) deck.step(1 / 30f, false, 0.5f);
        assertTrue(deck.still());
    }

    @Test
    public void recordTurnsClockwiseAtTheChosenSpeed() {
        Deck deck = new Deck();
        deck.settle(true, 0);
        deck.setRpm(Deck.REAL);
        for (int i = 0; i < 9; i++) deck.step(0.05f, true, 0);
        assertEquals(Math.PI / 2, deck.angle(), 0.02); // 0.45 s of a 1.8 s turn
        assertNotEquals(0, deck.angle(), 0.1);
    }

    @Test
    public void redTipRestsOffTheRecordAndMovesInwards() {
        Scene scene = new Scene(145);
        scene.setCover(plain(0xFFFFFF));
        Deck deck = new Deck();
        scene.draw(deck);
        float rest = redTip(scene);
        deck.settle(true, 0);
        scene.draw(deck);
        float first = redTip(scene);
        deck.settle(true, 1);
        scene.draw(deck);
        float last = redTip(scene);
        assertTrue(rest + " > " + first + " > " + last, rest > first + 0.04f && first > last + 0.06f);
        assertTrue(rest < 0.98f);
    }

    private static Cover plain(int colour) {
        int[] px = new int[64 * 64];
        Arrays.fill(px, colour);
        return new Cover(px, 64, 64);
    }

    @Test
    public void stripForTheTitleStaysBlackWithEveryCover() {
        Scene scene = new Scene(150);
        for (int colour : new int[] {0xFFFFFF, 0xFF0000, 0x00FF00, 0x2040FF, 0xFFE000}) {
            scene.setCover(plain(colour));
            Deck deck = new Deck();
            deck.settle(true, 0.5f);
            scene.draw(deck);
            for (int i = at(scene, 0, 0.69f); i < scene.paper.length; i++) {
                int c = scene.paper[i];
                assertTrue((c >> 16 & 255) < 16 && (c >> 8 & 255) < 16 && (c & 255) < 16);
            }
        }
    }

    /** How far across the popup the red tip is, 0..1. */
    private static float redTip(Scene s) {
        float sum = 0;
        int n = 0;
        for (int i = 0; i < s.ink.length; i++) {
            int r = s.ink[i] >> 16 & 255, g = s.ink[i] >> 8 & 255, b = s.ink[i] & 255;
            if (r > 240 && g < r * 0.60f && b > g * 0.60f && i / s.cols > s.rows * 0.4f) { // red, not amber
                sum += (i % s.cols + 0.5f) / s.cols;
                n++;
            }
        }
        assertTrue("red tip in view", n > 3);
        return sum / n;
    }
}
