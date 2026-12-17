package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/**
 * Issue #1 (2026-12-15, report 2238): the user's own profile with the weapon's popup open, "Immortal / +7 Void Javelin
 * [Range] / Damage 110.56K / +9.04% Critical Chance / +25.63% Attack Speed / +83.48% Critical Damage", Lvl 4. The
 * stored gear was still the one the app started with (a Sacred Sword); the profile check found 33 differences.
 * 4a88c1be and a16227f2 are two frames of that popup (the level label read "Lvl" "4" and "LLv1" "4"); 7c13026a is
 * the profile without a popup, a minute earlier.
 */
public class OwnItemTest {
    static final int W = 1272, H = 2772;
    static final String[] POPUPS = {"4a88c1be", "a16227f2"};

    @Test
    public void weaponPopupOverMyProfile() {
        for (String id : POPUPS)
            for (boolean words : new boolean[]{false, true}) {
                List<PickParser.Box> boxes = words ? Fixtures.words(id) : Fixtures.boxes(id);
                OwnItemParser.OwnItem o = OwnItemParser.parse(boxes, W, H);
                assertNotNull(id + " " + OwnItemParser.lastFailure, o);
                assertEquals(Slot.WEAPON, o.slot);
                assertEquals(7, o.rune);
                Item it = o.shown;
                assertEquals("Void Javelin [Range]", it.name);
                assertEquals("Immortal", it.rarity);
                assertEquals(id, 4, it.level);
                assertEquals("ranged", it.weaponType);
                assertEquals(110560, it.flatDamage, 1e-6);
                assertEquals(0, it.flatHealth, 1e-9);
                assertEquals(3, it.pct.size());
                assertEquals(9.04, it.get(Item.CRIT_CHANCE), 1e-9);
                assertEquals(25.63, it.get(Item.ATTACK_SPEED), 1e-9);
                assertEquals(83.48, it.get(Item.CRIT_DAMAGE), 1e-9);
                assertTrue(o.describe(), o.describe().startsWith("WEAPON +7 Immortal Lvl 4 Void Javelin [Range]"));
            }
    }

    /** Into the stored gear as Pick One holds it: the popup's 110.56K includes the +7 rune (x1.49). */
    @Test
    public void storedLikeAnEquippedCard() {
        Build b = Build.defaults();
        Item before = b.items.get(Slot.HELMET);
        OwnItemParser.OwnItem o = OwnItemParser.parse(Fixtures.boxes(POPUPS[0]), W, H);
        assertTrue(OwnItemParser.apply(b, o));
        Item w = b.items.get(Slot.WEAPON);
        assertEquals("Void Javelin [Range]", w.name);
        assertEquals("Immortal", w.rarity);
        assertEquals(4, w.level);
        assertEquals("ranged", w.weaponKind());
        assertEquals(110560 / 1.49, w.flatDamage, 1e-6);
        assertEquals(83.48, w.get(Item.CRIT_DAMAGE), 1e-9);
        assertEquals(7, b.rune(Slot.WEAPON));
        assertTrue(before == b.items.get(Slot.HELMET));   // the other slots stay
        // the same popup again (the next frame, or opened again): nothing to store
        assertFalse(OwnItemParser.apply(b, OwnItemParser.parse(Fixtures.words(POPUPS[1]), W, H)));
        // the shown value is not divided twice: stored with the rune it had
        assertEquals(110560 / 1.49, b.items.get(Slot.WEAPON).flatDamage, 1e-6);
    }

    /** The same weapon as a Pick One "Equipped" card (an earlier Pick One of the same user): the stored item is what that card gives. */
    @Test
    public void sameAsThePickOneCard() {
        PickParser.Pick pick = PickParser.parse(Fixtures.boxes("pick_exp_scythe_5subs"));
        assertNotNull(pick);
        Build b = Build.defaults();
        OwnItemParser.apply(b, OwnItemParser.parse(Fixtures.boxes(POPUPS[0]), W, H));
        assertEquals(pick.left.describe(), b.items.get(Slot.WEAPON).describe());
        assertEquals(pick.left.rarity, b.items.get(Slot.WEAPON).rarity);
        assertEquals(pick.left.level, b.items.get(Slot.WEAPON).level);
    }

    @Test
    public void runeNotShownUsesTheStoredOne() {
        List<PickParser.Box> boxes = new ArrayList<>();
        for (PickParser.Box x : Fixtures.boxes(POPUPS[0])) if (!x.text.equals("+7")) boxes.add(x);
        OwnItemParser.OwnItem o = OwnItemParser.parse(boxes, W, H);
        assertNotNull(OwnItemParser.lastFailure, o);
        assertEquals(-1, o.rune);
        Build b = Build.defaults();
        b.runes.put(Slot.WEAPON, 6);
        assertTrue(OwnItemParser.apply(b, o));
        assertEquals(110560 / 1.36, b.items.get(Slot.WEAPON).flatDamage, 1e-6);
        assertEquals(6, b.rune(Slot.WEAPON));
    }

    /** After the weapon is stored, the profile check finds fewer differences (its rune, level and rarity lines go). */
    @Test
    public void profileCheckSeesFewerDifferences() {
        ProfileParser.Profile p = ProfileParser.parseOwn(Fixtures.boxes("7c13026a"), W, H);
        assertNotNull(p);
        Build b = Build.defaults();
        List<T.Msg> before = OwnCheck.compare(b, p);
        assertTrue(OwnItemParser.apply(b, OwnItemParser.parse(Fixtures.boxes(POPUPS[0]), W, H)));
        List<T.Msg> after = OwnCheck.compare(b, p);
        assertTrue(before.size() + " -> " + after.size(), after.size() < before.size());
        assertTrue(text(before), text(before).contains("Weapon rune: profile +7"));
        // nothing about the weapon is left; its sub stats count in the totals now
        assertFalse(text(after), text(after).contains("Weapon"));
        assertTrue(text(after), text(after).contains("Crit Damage: profile 420.66%, stored gear 83.48%"));
    }

    static String text(List<T.Msg> msgs) {
        StringBuilder sb = new StringBuilder();
        for (T.Msg m : msgs) sb.append(m.en()).append('\n');
        return sb.toString();
    }

    /** Another player's item popup is never my gear: the build stays as it was. */
    @Test
    public void opponentPopupLeavesTheBuild() {
        // an opponent's weapon popup (2026-11-15): her profile has Add Friend
        for (String id : OtherItemTest.IDS) {
            assertNotNull(OtherItemParser.parse(Fixtures.words(id)));
            assertNull(id, OwnItemParser.parse(Fixtures.words(id), 1182, 2576));
        }
        // the same popup over a profile whose name is not the top bar's (someone else's, Add Friend not read)
        List<PickParser.Box> other = new ArrayList<>();
        for (PickParser.Box x : Fixtures.boxes(POPUPS[0]))
            other.add(x.t > 500 && x.text.equals("mloqr") ? new PickParser.Box("someone", x.l, x.t, x.r, x.b) : x);
        assertNull(OwnItemParser.parse(other, W, H));
        // my profile without a popup
        assertNull(OwnItemParser.parse(Fixtures.boxes("7c13026a"), W, H));
        Build b = Build.defaults();
        String before = b.items.get(Slot.WEAPON).describe();
        OwnItemParser.OwnItem none = OwnItemParser.parse(Fixtures.words(OtherItemTest.IDS[0]), 1182, 2576);
        if (none != null) OwnItemParser.apply(b, none);
        assertEquals(before, b.items.get(Slot.WEAPON).describe());
        assertEquals(Build.defaults().rune(Slot.WEAPON), b.rune(Slot.WEAPON));
    }
}
