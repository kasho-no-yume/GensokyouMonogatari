package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.TailPolicy;
import com.bitsson.gensokyou.danmaku.program.TimeDomain;
import com.bitsson.gensokyou.danmaku.program.author.CardProgram;
import com.bitsson.gensokyou.danmaku.program.author.MemberProgram;
import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.bitsson.gensokyou.danmaku.program.ops.*;

import java.util.List;

/** Test-only adversarial fixtures. None is installed in BossProgramCards. */
final class PlaytestFixtures {
    private PlaytestFixtures() {}

    static CardProgram.Compiled aimed() {
        var card = new CardProgram("playtest:aimed");
        var targets = card.targets("players", 64, 1);
        var member = MemberProgram.attack("aimed", MemberProgram.styled(new Patterns.Point(Vec3.ZERO, Vec3.Z),
                "sphere", "cyan", .15, 1, .25, "personal"), new Paths.Linear(Vec3.Z, .3), 100)
                .aimAtTarget().build();
        for (int i = 0; i < 3; i++) {
            int index = i;
            card.at(i * 12L, c -> c.fire(c.aimed("gun" + index, targets, 0, Vec3.ZERO), member, 4, 73 + index));
        }
        return card.loop(60, TailPolicy.RETAIN_UNTIL_LIFETIME);
    }

    static CardProgram.Compiled stationary(Vec3 position, boolean laser, boolean hidden, long warning, int interval) {
        var card = new CardProgram("playtest:stationary_" + laser + "_" + hidden).clearance(0);
        var targets = card.targets("players", 64, 1);
        var arena = card.arena("arena", targets);
        var member = MemberProgram.attack("contact", MemberProgram.styled(new Patterns.Point(position, Vec3.Z),
                laser ? "laser" : "sphere", "red", .2, 1, .3, "field"), new Paths.Hold(), 100)
                .fixedDirection();
        if (laser) member.laser(24, false, interval);
        if (hidden) member.hiddenCycle(TimeDomain.MEMBER_AGE, 20, 10, 0);
        card.fire(arena, member.build(), warning, 89);
        return card.once();
    }

    static CardProgram.Compiled escape() {
        return stationary(new Vec3(12, 1, 14), false, false, 0, 1);
    }

    static CardProgram.Compiled permanentEscape() {
        var card = new CardProgram("playtest:permanent_escape").clearance(0);
        var targets = card.targets("players", 64, 1);
        card.fire(card.arena("field", targets), MemberProgram.attack("repeated disjoint point",
                MemberProgram.styled(new Patterns.Point(new Vec3(12, 1, 14), Vec3.Z), "sphere", "blue", .2, 1, .3, "field"),
                new Paths.Hold(), 100).fixedDirection().build(), 0, 109);
        return card.loop(60, TailPolicy.RETAIN_UNTIL_LIFETIME);
    }

    /** A declared x-only route changes direction between two warned fields; other routes remain unclassified. */
    static CardProgram.Compiled directionalTurn() {
        var card = new CardProgram("playtest:directional_turn").clearance(0);
        var targets = card.targets("players", 64, 1);
        card.fire(card.arena("first", targets), MemberProgram.attack("leave origin",
                MemberProgram.styled(new Patterns.Point(new Vec3(0, 1, 0), Vec3.Z), "laser", "blue", .35, 1, .4, "field"),
                new Paths.Hold(), 12).fixedDirection().laser(28, true, 5).build(), 20, 113);
        var points = new java.util.ArrayList<Pattern>();
        for (int x = 2; x <= 32; x += 2) points.add(new Patterns.Point(new Vec3(x, 1, 0), Vec3.Z));
        var second = MemberProgram.attack("return from positive half",
                MemberProgram.styled(new Patterns.Union(points), "laser", "red", 1.05, 1, 1.05, "field"),
                new Paths.Hold(), 24).fixedDirection().laser(28, true, 5).build();
        card.at(30, q -> q.fire(q.arena("second", targets), second, 20, 127));
        return card.once();
    }

    static CardProgram.Compiled turning() {
        var card = new CardProgram("playtest:turning").clearance(0);
        var targets = card.targets("players", 64, 1);
        var arena = card.arena("arena", targets);
        for (int i = 0; i < 2; i++) {
            int phase = i;
            card.at(i * 30L, c -> c.fire(arena, MemberProgram.attack("two beats",
                    MemberProgram.styled(new Patterns.Point(new Vec3(phase == 0 ? 0 : 3, 1, 14), Vec3.Z),
                            "sphere", "blue", .5, 1, .6, "field"), new Paths.Hold(), 25)
                    .fixedDirection().build(), 20, 101 + phase));
        }
        return card.once();
    }

    static CardProgram.Compiled unannounced() {
        var card = new CardProgram("playtest:unannounced").clearance(0);
        var targets = card.targets("players", 64, 1);
        card.fire(card.arena("arena", targets), MemberProgram.attack("enclosure",
                MemberProgram.styled(new Patterns.Point(new Vec3(0, 1, 0), Vec3.Z),
                        "sphere", "red", 8, 1, 8, "field"), new Paths.Linear(Vec3.Z, 20), 40)
                .fixedDirection().build(), 0, 103);
        return card.once();
    }

    static CardProgram.Compiled curve() {
        var card = new CardProgram("playtest:curve").clearance(0);
        var targets = card.targets("players", 64, 1);
        var path = new Paths.Segments(List.of(new Paths.Segment("arc", 20, new Paths.Arc(Vec3.Z, Vec3.Y, .1, .2)),
                new Paths.Segment("line", 20, new Paths.Linear(Vec3.Z, .2))), Paths.Tail.END);
        card.fire(card.arena("arena", targets), MemberProgram.attack("curve",
                MemberProgram.styled(new Patterns.Point(new Vec3(3, 1, 5), Vec3.Z),
                        "sphere", "gold", .2, 1, .3), path, 40).fixedDirection().build(), 0, 107);
        return card.once();
    }
}
