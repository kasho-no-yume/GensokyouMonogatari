package com.bitsson.gensokyou.danmaku.program.content;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.danmaku.program.TailPolicy;
import com.bitsson.gensokyou.danmaku.program.TimeDomain;
import com.bitsson.gensokyou.danmaku.program.author.CardProgram;
import com.bitsson.gensokyou.danmaku.program.author.MemberProgram;
import com.bitsson.gensokyou.danmaku.program.math.ScalarCurve;
import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.bitsson.gensokyou.danmaku.program.ops.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import static java.lang.Math.toRadians;

/** 露米娅 v6。公共阵列按场地定轴；点名按释放拍采样。 */
public final class RumiaPrograms {
    private RumiaPrograms() {}
    private static final String SILVER = "#C8DEFF", GOLD = "#FFE49E", VIOLET = "#9A6BFF",
            INDIGO = "#5C7AEA", CRIMSON = "#E05A7A";
    private static final Vec3 SOURCE = new Vec3(0, .6, 0);

    private static ScalarCurve ramp(double a, double b, int ticks) {
        return new ScalarCurve(List.of(new ScalarCurve.Key(0, a), new ScalarCurve.Key(ticks, b)));
    }

    private static Presentation.Profile cue(int life, String sound, String key) {
        return new Presentation.Profile(List.of(new Presentation.Window(TimeDomain.MEMBER_AGE, 0, life)),
                null, null, List.of(), List.of(new Presentation.SoundCue(TimeDomain.MEMBER_AGE, 0,
                Gensokyou.id(sound).toString(), key)));
    }

    private static BossProgramCards.Card finish(int index, CardProgram c, int cycle, String... notes) {
        return new BossProgramCards.Card(index, "spellcard.gensokyou.rumia." + index,
                (6 - index) / 5.0, cycle, 0, c.loop(cycle, TailPolicy.RETAIN_UNTIL_LIFETIME), List.of(notes));
    }

    private static void personal(CardProgram c, int tick, String key, Actions.ChildProgram shot, int warning) {
        c.at(tick, q -> {
            var targets = q.targets(key + "Targets", 48, 5);
            for (int slot = 0; slot < 5; slot++) {
                var g = q.aimed(key + slot, targets, slot, SOURCE);
                q.fire(g, shot, warning, 1000L + tick * 5L + slot);
            }
        });
    }

    private static Actions.ChildProgram cross(String key, String color) {
        var pair = new Patterns.Union(List.of(new Patterns.Point(new Vec3(-4, 1, 0), Vec3.Z),
                new Patterns.Point(new Vec3(4, -1, 0), Vec3.Z)));
        return MemberProgram.attack(key, MemberProgram.styled(pair, "laser", color, .25, 1, .35, key),
                        new Paths.Hold(), 20).aimAtTarget().laser(44, true, 10)
                .presentation(cue(20, "warn_shift", key)).build();
    }

    private static BossProgramCards.Card moonlightRay() {
        var c = new CardProgram("gensokyou:rumia_moonlight_ray");
        // 横向和纵向两对相反扫向交替。侧翼光源在扫过旧焦点前先截过两侧航线。
        for (int i = 0; i < 12; i++) {
            int w = i;
            int sign = w % 2 == 0 ? 1 : -1;
            var turn = new ScalarCurve(List.of(new ScalarCurve.Key(0, toRadians(76 * sign)),
                    new ScalarCurve.Key(30, 0), new ScalarCurve.Key(46, toRadians(-22 * sign))));
            Vec3 axis = switch (w / 2 % 3) {
                case 0 -> Vec3.Y;
                case 1 -> Vec3.X;
                default -> Vec3.X.rotate(Vec3.Z, toRadians(45));
            };
            var sources = new Patterns.Union(List.of(
                    new Patterns.AroundPoint(12, Vec3.ZERO, 37, 40, 1, 0, 71 + w),
                    new Patterns.AxisNodes(axis.cross(Vec3.Z), List.of(-39., 39.), List.of(Vec3.Z), 0),
                    new Patterns.AxisNodes(Vec3.Z, List.of(-39., 39.), List.of(Vec3.Z), 0)));
            var beam = MemberProgram.attack("moonFocus", MemberProgram.styled(sources,
                            "laser", w % 2 == 0 ? SILVER : VIOLET, .32, 1, .4, "moonWeb"),
                            new Paths.Hold(), 46).aimAtTarget().laser(76, true, 12)
                    .transform(new Transforms.Rotate(axis, turn, Vec3.ZERO))
                    .presentation(cue(46, "warn_shift", "focus" + w)).build();
            c.at(w * 16, q -> {
                var targets = q.targets("sky" + w, 48, 5);
                q.fire(q.aimed("focus" + w, targets, 0, SOURCE), beam, 20, 1100 + w);
            });
            if (w % 3 == 1) personal(c, w * 16 + 8, "cross" + w, cross("moonCross", GOLD), 24);
        }
        return finish(1, c, 192, "月光射线 · 错拍聚焦", "每16 tick 从外球面采样一批16束月光。",
                "银紫光束沿不同轴扫向各自拍下的站位。", "金色交叉光逐人锁点。", "横穿扫线，避开上一拍的交点。");
    }

    private static Pattern wing(int side, double roll, String tag) {
        var points = new ArrayList<Pattern>();
        for (int i = 0; i < 9; i++) {
            double u = i / 8.0;
            Vec3 p = new Vec3(side * (1 + 7 * u), 2 * Math.sin(Math.PI * u), -2 * u).rotate(Vec3.Z, roll);
            points.add(MemberProgram.styled(new Patterns.Point(p, Vec3.Z), i % 2 == 0 ? "star_prism" : "sphere",
                    side < 0 ? VIOLET : CRIMSON, .32, 1, .64, tag, i == 8 ? "tip" : "wing"));
        }
        return new Patterns.Union(points);
    }

    private static BossProgramCards.Card nightBird() {
        var c = new CardProgram("gensokyou:rumia_night_bird");
        var feather = MemberProgram.attack("feather", MemberProgram.styled(new Patterns.Fan(3, toRadians(110), 0),
                "sphere", INDIGO, .3, 1, .6, "feather"), new Paths.Linear(Vec3.Z, .08), 100)
                .templateDirections().piercing().build();
        var volley = MemberProgram.attack("tipShot", MemberProgram.styled(new Patterns.Fan(3, toRadians(28), 0),
                "star_prism", GOLD, .3, 1, .6, "tipShot"), new Paths.Linear(Vec3.Z, .56), 84)
                .templateDirections().presentation(cue(84, "shot_normal", "tip")).build();
        for (int i = 0; i < 8; i++) {
            int w = i, pair = i / 2, side = (i + pair) % 2 == 0 ? -1 : 1;
            int t = pair * 96 + (i % 2) * (pair < 2 ? 32 : 22);
            double roll = pair < 2 ? 0 : Math.PI / 2;
            var sweep = new Paths.Bezier(List.of(Vec3.ZERO, new Vec3(side * 8, -side * 7, 15).rotate(Vec3.Z, roll),
                    new Vec3(-side * 10, side * 3, 34).rotate(Vec3.Z, roll)), 78, Paths.TimeMap.LINEAR, Paths.Tail.HOLD);
            var arc = MemberProgram.attack("wing" + w, wing(side, roll, "roam"), sweep, 80)
                    .fixedDirection().piercing().emit(new Selection.Tag("roam"), 26, 30, 2, feather)
                    .presentation(cue(80, "boss_burst", "wing" + w)).build();
            c.at(t, q -> {
                var targets = q.targets("flight" + w, 48, 5);
                var axis = q.aimed("arc" + w, targets, 0, SOURCE);
                q.fire(axis, arc, 12, 2000 + w);
                for (int slot = 0; slot < 5; slot++) {
                    var tip = q.aimed("tip" + w + "_" + slot, targets, slot,
                            SOURCE.add(new Vec3(side * 8, 0, -2).rotate(Vec3.Z, roll)));
                    q.fire(tip, volley, 20, 2100 + 20 * w + slot);
                }
            });
        }
        // 羽幕从球外穿场，错开俯仰和航向。中间连续三列留空。
        for (int i = 0; i < 8; i++) {
            int w = i;
            var sheet = new Patterns.ParallelGrid(11, 25, 2.65, 2.3,
                    w % 2 == 0 ? java.util.Set.of(8, 9, 10) : java.util.Set.of(14, 15, 16), new Vec3(0, 0, -37));
            var curtain = MemberProgram.attack("feathers" + w, MemberProgram.styled(sheet, "star_prism",
                            w % 2 == 0 ? VIOLET : CRIMSON, .84, 1, .94, "birdShell"),
                            new Paths.Linear(Vec3.Z, .65), 114).fixedDirection().piercing()
                    .transform(new Transforms.Compose(List.of(
                            new Transforms.Rotate(Vec3.Z, ramp(toRadians(-30), toRadians(30), 114), Vec3.ZERO),
                            new Transforms.Rotate(Vec3.X, ScalarCurve.constant(toRadians(w % 2 == 0 ? 22 : -42)), Vec3.ZERO),
                            new Transforms.Rotate(Vec3.Y, ScalarCurve.constant(toRadians(w * 107)), Vec3.ZERO))))
                    .build();
            c.at(i * 48, q -> q.fire(q.arena("veil" + w, q.targets("sky" + w, 64, 5)), curtain, 24, 2600 + w));
        }
        return finish(2, c, 384, "夜鸟 · 交错航道", "紫绯羽幕从场外错向掠过，弧翼两次留羽。", "两侧翼尖打出三发金星扇。",
                "从刚掠过的翼根换道，留意旧羽。", "后半转为上下交错，间隔由32缩至22 tick。");
    }

    private static BossProgramCards.Card demarcation() {
        var c = new CardProgram("gensokyou:rumia_demarcation");
        var radius = new ScalarCurve(List.of(new ScalarCurve.Key(0, 38), new ScalarCurve.Key(60, 11),
                new ScalarCurve.Key(76, 11), new ScalarCurve.Key(128, 37)));
        var pin = MemberProgram.attack("pin", MemberProgram.styled(new Patterns.ParallelGrid(3, 5, 1.05, 1.1,
                        java.util.Set.of(), Vec3.ZERO), "star_prism", GOLD, .44, 1, .88, "borderCore"),
                new Paths.Linear(Vec3.Z, .54), 76).fixedDirection().presentation(cue(76, "boss_burst", "pin")).build();
        for (int i = 0; i < 3; i++) {
            int w = i, t = i * 120;
            for (int layer = 0; layer < 2; layer++) {
                int k = w * 2 + layer;
                var sphere = new Patterns.Shell(15, 32, 1, toRadians(36), toRadians(75 * k));
                var belt = MemberProgram.attack("border" + k, MemberProgram.styled(sphere,
                                "sphere", layer == 0 ? VIOLET : SILVER, 1.08, 1, 1.12, "borderSphere"),
                                new Paths.Hold(), 128).fixedDirection().piercing()
                        .transform(new Transforms.Compose(List.of(new Transforms.Scale(radius),
                                new Transforms.Rotate(Vec3.Z, ramp(0, toRadians(layer == 0 ? 120 : -120), 128), Vec3.ZERO),
                                new Transforms.Rotate(Vec3.X, ramp(toRadians(45 + k * 37), toRadians(115 + k * 37), 128), Vec3.ZERO))))
                        .presentation(cue(128, "warn_shift", "border" + k)).build();
                c.at(t + layer * 60, q -> {
                    var g = q.arena("border" + k, q.targets("sky" + k, 64, 5));
                    q.lockMovement(g, 60);
                    q.fire(g, belt, 20, 3000 + k);
                });
            }
            personal(c, t + 25, "pin" + w, pin, 20);
            personal(c, t + 78, "return" + w, pin, 20);
        }
        return finish(3, c, 360, "境界线 · 多层开口球界", "银紫球界从38格内收至11格，再向外展开。", "金色界钉分两拍贯穿旧站位。",
                "引开界钉，趁多层错位缺口连续穿界。", "每60 tick 换层，观察下一层开口。");
    }

    private static BossProgramCards.Card darkSideOfTheMoon() {
        var c = new CardProgram("gensokyou:rumia_dark_side");
        String[] names = {"innerMoon", "midMoon", "outerMoon"};
        String[] colors = {VIOLET, INDIGO, SILVER};
        c.at(0, q -> {
            var sky = q.targets("sky", 64, 5);
            for (int i = 0; i < 3; i++) {
                var axis = q.arena(names[i], sky);
                if (i == 0) q.lockMovement(axis, 220);
                double r = 9 + 8 * i;
                var keys = new ArrayList<ScalarCurve.Key>();
                keys.add(new ScalarCurve.Key(0, 39));
                for (int t = 25; t <= 175; t += 50) {
                    keys.add(new ScalarCurve.Key(t, r));
                    keys.add(new ScalarCurve.Key(t + 25, r + 9));
                }
                var moon = MemberProgram.attack(names[i], MemberProgram.styled(new Patterns.Shell(7 + 2 * i, 20 + 6 * i, 1,
                                        toRadians(54), toRadians(i * 120)), "sphere", colors[i], .88, 1, .96, names[i]),
                                new Paths.Hold(), 215).fixedDirection().piercing()
                        .transform(new Transforms.Compose(List.of(new Transforms.Scale(new ScalarCurve(keys)),
                                new Transforms.Rotate(Vec3.X, ramp(toRadians(55 + 30 * i), toRadians(125 - 30 * i), 215), Vec3.ZERO),
                                new Transforms.Rotate(Vec3.Y, ramp(0, toRadians(i == 1 ? -160 : 160), 215), Vec3.ZERO))))
                        .presentation(cue(215, "warn_shift", "moon"))
                        .hiddenCycle(TimeDomain.MEMBER_AGE, 100, 40, i == 1 ? 50 : 0).build();
                q.fire(axis, moon, 18 + i * 2, 4100 + i);
            }
        });
        var shards = MemberProgram.attack("shards", MemberProgram.styled(new Patterns.Fan(9, toRadians(100), 0),
                "sphere", SILVER, .28, 1, .56, "shard"), new Paths.Linear(Vec3.Z, .38), 84).templateDirections().build();
        var seed = MemberProgram.attack("seed", MemberProgram.styled(new Patterns.Fan(3, toRadians(44), 0),
                        "star_prism", GOLD, .35, 1.1, .7, "seed"), new Paths.Segments(List.of(
                        new Paths.Segment("fly", 35, new Paths.SpeedCurve(Vec3.Z, ramp(.6, 0, 35))),
                        new Paths.Segment("hover", 15, new Paths.Hold())), Paths.Tail.HOLD), 60)
                .templateDirections().replace(new Selection.Tag("seed"), new Actions.AtAge(50), shards, Actions.OnReject.END_PARENT)
                .presentation(cue(60, "boss_burst", "eclipse")).build();
        for (int t = 15; t < 200; t += 50) personal(c, t, "seed" + t, seed, 0);
        return finish(4, c, 240, "月之暗面 · 明暗换层", "三层月壳从9、17、25格向外扫9格。", "星棱悬停15 tick 后各裂成九发。",
                "半透明月壳可穿，趁交替换层。", "内外层和中层交替，交接留出虚化窗口。");
    }

    private static BossProgramCards.Card midnightBird() {
        var c = new CardProgram("gensokyou:rumia_midnight_bird");
        int[] tilt = {0, 32, -32, 52, -52};
        for (int i = 0; i < 12; i++) {
            int w = i;
            // 多纬度星环从球外斜切入场，两批反向旋转。
            var ring = MemberProgram.attack("stars" + w, MemberProgram.styled(new Patterns.Shell(9, 34, 1,
                            toRadians(45), toRadians(w * 110)), "sphere", INDIGO, .92, 1, 1, "starRing"),
                            new Paths.Hold(), 110).fixedDirection().piercing()
                    .transform(new Transforms.Compose(List.of(new Transforms.Scale(ramp(38, 7, 110)),
                            new Transforms.Rotate(Vec3.Z, ramp(0, toRadians(w % 2 == 0 ? 160 : -160), 110), Vec3.ZERO),
                            new Transforms.Rotate(Vec3.X, ramp(toRadians(tilt[w % 5]), toRadians(tilt[w % 5] + 100), 110), Vec3.ZERO))))
                    .build();
            c.at(48 * w, q -> q.fire(q.arena("ring" + w, q.targets("sky" + w, 64, 5)), ring, 24, 5000 + w));
        }
        int[] spacing = {48, 38, 30, 24};
        var signal = cross("midnightCross", SILVER);
        for (int group = 0; group < spacing.length; group++) {
            int base = 144 * group;
            c.at(base + 24, q -> {
                var g = q.aimed("signal" + base, q.targets("mark" + base, 48, 5), 0, SOURCE);
                q.fire(g, signal, 28, 5400 + base);
            });
            for (int batch = 0; batch < group + 2; batch++) {
                int t = base + batch * spacing[group];
                int side = batch % 2 == 0 ? -1 : 1;
                double roll = toRadians(group == 0 ? 0 : 90 * batch + 45 * group);
                // 速度曲线末键为零，18 tick 后悬停到重瞄。用开口弧编码整翼。
                var path = new Paths.SpeedCurve(new Vec3(side, 0, group >= 2 ? side : .3).rotate(Vec3.Z, roll), ramp(.22, 0, 18));
                var arc = new Patterns.Ring(14, 6, toRadians(244), roll + (side > 0 ? Math.PI : 0));
                var flock = MemberProgram.attack("flock" + t, MemberProgram.styled(arc, "star_prism",
                                side < 0 ? VIOLET : CRIMSON, .3, 1.15, .6, "flock"), path, 124)
                        .fixedDirection().build();
                var groups = new ArrayList<CardProgram.Group>();
                c.at(t, q -> {
                    var targets = q.targets("birds" + t, 48, 5);
                    for (int slot = 0; slot < 5; slot++) {
                        var g = q.aimed("rush" + t + "_" + slot, targets, slot, SOURCE);
                        groups.add(g);
                        q.fire(g, flock, 0, 5100 + 5L * t + slot);
                    }
                });
                c.at(t + 43, q -> {
                    for (int slot = 0; slot < 5; slot++) q.reaim(groups.get(slot), slot, new Selection.Tag("flock"), .56);
                });
            }
        }
        return finish(5, c, 576, "子夜之鸟 · 递增扑杀", "九纬星环从38格向内旋收，每48 tick 换门。", "双翼依次发动二、三、四、五连扑。",
                "看交叉月光转向，利用下一翼悬停换高度。", "间隔48、38、30、24 tick，末批在571 tick 扑出。");
    }

    public static BossProgramCards.Deck deck() {
        return new BossProgramCards.Deck("rumia", null, List.of(moonlightRay(), nightBird(), demarcation(),
                darkSideOfTheMoon(), midnightBird()), List.of("谱面 v6 · 公共航域与个人换位"));
    }

    public static Map<Integer, String> checkpoints(int card) {
        return switch (card) {
            case 1 -> Map.of(20, "银光起扫", 50, "首批聚焦", 66, "紫光聚焦", 130, "多轴交错");
            case 2 -> Map.of(12, "左翼", 44, "右翼留羽", 68, "留羽", 226, "上下交错");
            case 3 -> Map.of(22, "外界内收", 84, "双层错门", 122, "内外相交", 195, "反向旋收");
            case 4 -> Map.of(45, "内外显现", 65, "星棱分裂", 80, "中层显现", 170, "外弧回收");
            case 5 -> Map.of(43, "首扑", 187, "三连扑", 331, "四连扑", 571, "五连扑收尾");
            default -> throw new IllegalArgumentException("Rumia card 1..5 required");
        };
    }
}
