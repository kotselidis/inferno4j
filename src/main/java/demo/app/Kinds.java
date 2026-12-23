package demo.app;

import java.util.HashMap;
import java.util.Map;

/** What can stand in a level, by its number in the WAD. */
final class Kinds {

    /** Letters of the frames: walking, attacking, in pain, dying. */
    record Monster(String sprite, int health, float speed, float radius, float height, int painChance, String walk, String attack, String pain, String death, Attack how, String shot,
            String wakes, String hurts, String dies, String fires) {
    }

    enum Attack {
        BULLET, SHELLS, BALL, BITE, CHARGE
    }

    /** @param light how bright it is, red, green and blue; null if it does not shine */
    record Decor(String sprite, String frames, float radius, boolean hangs, float[] light) {
    }

    record Item(String sprite, String frames, String gives, int amount) {
    }

    static final Map<Integer, Monster> MONSTERS = Map.of(
            3004, new Monster("POSS", 20, 8, 20, 56, 200, "ABCD", "EFE", "G", "HIJKL", Attack.BULLET, null, "DSPOSIT1", "DSPOPAIN", "DSPODTH1", "DSPISTOL"),
            9, new Monster("SPOS", 30, 8, 20, 56, 170, "ABCD", "EFE", "G", "HIJKL", Attack.SHELLS, null, "DSPOSIT2", "DSPOPAIN", "DSPODTH2", "DSSHOTGN"),
            3001, new Monster("TROO", 60, 8, 20, 56, 200, "ABCD", "EFG", "H", "IJKLM", Attack.BALL, "BAL1", "DSBGSIT1", "DSPOPAIN", "DSBGDTH1", "DSFIRSHT"),
            3002, new Monster("SARG", 150, 10, 30, 56, 180, "ABCD", "EFG", "H", "IJKLMN", Attack.BITE, null, "DSSGTSIT", "DSDMPAIN", "DSSGTDTH", "DSSGTATK"),
            58, new Monster("SARG", 150, 10, 30, 56, 180, "ABCD", "EFG", "H", "IJKLMN", Attack.BITE, null, "DSSGTSIT", "DSDMPAIN", "DSSGTDTH", "DSSGTATK"),
            3006, new Monster("SKUL", 100, 8, 16, 56, 256, "AB", "CD", "E", "FGHIJK", Attack.CHARGE, null, "DSSKLATK", "DSDMPAIN", "DSFIRXPL", "DSSKLATK"),
            3005, new Monster("HEAD", 400, 8, 31, 56, 128, "A", "BCD", "E", "GHIJKL", Attack.BALL, "BAL2", "DSCACSIT", "DSDMPAIN", "DSCACDTH", "DSFIRSHT"),
            3003, new Monster("BOSS", 1000, 8, 24, 64, 50, "ABCD", "EFG", "H", "IJKLMNO", Attack.BALL, "BAL7", "DSBRSSIT", "DSDMPAIN", "DSBRSDTH", "DSFIRSHT"));

    static final Map<Integer, Item> ITEMS = new HashMap<>();
    static final Map<Integer, Decor> DECOR = new HashMap<>();

    static {
        item(2011, "STIM", "A", "health", 10);
        item(2012, "MEDI", "A", "health", 25);
        item(2014, "BON1", "ABCDCB", "bonus", 1);
        item(2013, "SOUL", "ABCDCB", "bonus", 100);
        item(2015, "BON2", "ABCDCB", "armour+", 1);
        item(2018, "ARM1", "AB", "armour", 100);
        item(2019, "ARM2", "AB", "armour", 200);
        item(2007, "CLIP", "A", "bullets", 10);
        item(2048, "AMMO", "A", "bullets", 50);
        item(2008, "SHEL", "A", "shells", 4);
        item(2049, "SBOX", "A", "shells", 20);
        item(2010, "ROCK", "A", "rockets", 1);
        item(2046, "BROK", "A", "rockets", 5);
        item(2047, "CELL", "A", "cells", 20);
        item(17, "CELP", "A", "cells", 100);
        item(8, "BPAK", "A", "pack", 1);
        item(2001, "SHOT", "A", "weapon", 2);
        item(2002, "MGUN", "A", "weapon", 3);
        item(2003, "LAUN", "A", "weapon", 4);
        item(2004, "PLAS", "A", "weapon", 5);
        item(2005, "CSAW", "A", "weapon", 0);
        item(5, "BKEY", "AB", "key", 0);
        item(40, "BSKU", "AB", "key", 0);
        item(6, "YKEY", "AB", "key", 1);
        item(39, "YSKU", "AB", "key", 1);
        item(13, "RKEY", "AB", "key", 2);
        item(38, "RSKU", "AB", "key", 2);
        item(2023, "PSTR", "A", "health", 100);
        item(2025, "SUIT", "A", "suit", 60);

        float[] warm = {1, 0.66f, 0.28f};
        float[] red = {1, 0.16f, 0.06f};
        float[] green = {0.15f, 1, 0.2f};
        float[] blue = {0.2f, 0.35f, 1};
        decor(2028, "COLU", "A", 16, warm, 1.2f);
        decor(34, "CAND", "A", 0, warm, 0.35f);
        decor(35, "CBRA", "A", 16, warm, 1);
        decor(44, "TBLU", "ABCD", 16, blue, 1.6f);
        decor(45, "TGRN", "ABCD", 16, green, 1.4f);
        decor(46, "TRED", "ABCD", 16, red, 1.6f);
        decor(55, "SMBT", "ABCD", 16, blue, 1.1f);
        decor(56, "SMGT", "ABCD", 16, green, 1);
        decor(57, "SMRT", "ABCD", 16, red, 1.1f);
        decor(70, "FCAN", "ABC", 16, new float[] {1, 0.5f, 0.12f}, 1.5f);
        decor(42, "FSKU", "ABC", 16, red, 0.8f);
        decor(41, "CEYE", "ABCB", 16, green, 0.5f);
        decor(48, "ELEC", "A", 16, null, 0);
        decor(30, "COL1", "A", 16, null, 0);
        decor(31, "COL2", "A", 16, null, 0);
        decor(32, "COL3", "A", 16, null, 0);
        decor(33, "COL4", "A", 16, null, 0);
        decor(36, "COL5", "AB", 16, null, 0);
        decor(37, "COL6", "A", 16, null, 0);
        decor(43, "TRE1", "A", 16, null, 0);
        decor(47, "SMIT", "A", 16, null, 0);
        decor(54, "TRE2", "A", 32, null, 0);
        decor(15, "PLAY", "N", 0, null, 0);
        decor(10, "PLAY", "W", 0, null, 0);
        decor(12, "PLAY", "W", 0, null, 0);
        decor(18, "POSS", "L", 0, null, 0);
        decor(19, "SPOS", "L", 0, null, 0);
        decor(20, "TROO", "M", 0, null, 0);
        decor(21, "SARG", "N", 0, null, 0);
        decor(24, "POL5", "A", 0, null, 0);
        decor(25, "POL1", "A", 16, null, 0);
        decor(26, "POL6", "AB", 16, null, 0);
        decor(27, "POL4", "A", 16, null, 0);
        decor(28, "POL2", "A", 16, null, 0);
        decor(29, "POL3", "AB", 16, red, 0.3f);
        for (int i = 0; i < 5; i++) {
            DECOR.put(49 + i, new Decor("GOR" + (i + 1), i == 0 ? "ABCB" : "A", 16, true, null));
            DECOR.put(59 + i, new Decor("GOR" + new int[] {2, 4, 3, 5, 1}[i], "A", 0, true, null));
        }
    }

    private Kinds() {
    }

    private static void item(int number, String sprite, String frames, String gives, int amount) {
        ITEMS.put(number, new Item(sprite, frames, gives, amount));
    }

    private static void decor(int number, String sprite, String frames, float radius, float[] colour, float strength) {
        float[] light = colour == null ? null : new float[] {colour[0] * strength, colour[1] * strength, colour[2] * strength};
        DECOR.put(number, new Decor(sprite, frames, radius, false, light));
    }
}
