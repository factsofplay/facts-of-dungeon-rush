package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * The maintainer's Orange Cloak (383486a3, 2026-11-29): "-2.83% Companion" / "Cooldown" on two rows. With the second row lost
 * the sub stat was dropped without a word, and one frame advised against the cloak with it missing.
 */
public class CloakCompanionTest {
    static List<PickParser.Box> popup(String... gone) {
        List<PickParser.Box> out = new ArrayList<>();
        outer:
        for (PickParser.Box b : Fixtures.boxes("383486a3")) {
            // the app's own panel of that version, under the popup
            if (b.t > 1800) continue;
            for (String g : gone) if (b.text.equals(g)) continue outer;
            out.add(b);
        }
        return out;
    }

    @Test
    public void fullPopup() {
        DetailParser.Detail d = DetailParser.parse(popup());
        assertNotNull(DetailParser.lastFailure, d);
        assertEquals("Uncommon", d.item.rarity);
        assertEquals(1, d.item.level);
        assertEquals(10.0, d.item.get(Item.DAMAGE), 1e-9);
        assertEquals(10.0, d.item.get(Item.HEALTH), 1e-9);
        assertEquals(-2.83, d.item.get(Item.COMP_COOLDOWN), 1e-9);
    }

    @Test
    public void wrappedCooldownLost() {
        DetailParser.Detail d = DetailParser.parse(popup("Cooldown"));
        assertNotNull(DetailParser.lastFailure, d);
        assertEquals(-2.83, d.item.get(Item.COMP_COOLDOWN), 1e-9);
    }

    @Test
    public void plusCompanionAloneIsUnread() {
        List<PickParser.Box> b = popup("Cooldown", "-2.83%Companion");
        PickParser.Box l = Fixtures.boxes("383486a3").stream().filter(x -> x.text.equals("-2.83%Companion")).findFirst().get();
        b.add(new PickParser.Box("+5.12%Companion", l.l, l.t, l.r, l.b));
        DetailParser.pixels = null;
        assertNull("damage or cooldown: not guessed", DetailParser.parse(b));
    }

    @Test
    public void reasonNamesWhatIsMissing() {
        CapeAdvice.Result r = new CapeAdvice.Result();
        r.noBurn = T.m("cape.nb.level");
        r.winCand = 0.1;
        r.winCur = 0.3;
        T.Msg[] l = CapeAdvice.lines(r);
        assertEquals("this cape's level not read: upgrading by burning not counted", l[5].en());
        assertEquals("bu pelerinin seviyesi okunamadı: yakarak yükseltme hesaba katılmadı", l[5].in(T.TR));
    }

    /** The Companions grid ("Equip Best", three "Equipped") is no equipment popup. */
    @Test
    public void companionsGridIsNoDetail() {
        org.junit.Assert.assertFalse(DetailParser.looksLikeDetail(Fixtures.boxes("companions_grid_1028")));
    }

    /** A clan member's profile after a friend request: "Sent" instead of "Add Friend" is still his profile. */
    @Test
    public void profileWithSentFriendRequest() {
        java.util.List<PickParser.Box> b = Fixtures.boxes("profile_sent_oppp");
        org.junit.Assert.assertTrue(ProfileParser.isProfileContext(b));
        org.junit.Assert.assertFalse(CompanionParser.looksLikePetPopup(b));
        ProfileParser.Profile p = ProfileParser.parse(b, 1272, 2772);
        org.junit.Assert.assertNotNull(p);
        org.junit.Assert.assertEquals(Fixtures.name("oppp"), p.name);
        // his exceptional sub stats, read from his stat list like the others
        org.junit.Assert.assertEquals(15.46, p.stats.get(Item.TRIPLE), 1e-6);
        org.junit.Assert.assertEquals(3.46, p.stats.get(Item.MEGA_CRIT), 1e-6);
        org.junit.Assert.assertEquals(16.65, p.stats.get(Item.MOVE_SPEED), 1e-6);
        org.junit.Assert.assertEquals(40.85, Math.abs(p.stats.get(Item.CRIT_TAKEN)), 1e-6);
    }
}
