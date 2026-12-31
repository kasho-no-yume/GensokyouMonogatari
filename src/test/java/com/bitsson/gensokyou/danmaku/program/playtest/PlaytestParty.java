package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.bitsson.gensokyou.danmaku.program.server.DanmakuWorldRuntime;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** One authority and one action clock. Roster order is stable; captured target order can change every wave. */
final class PlaytestParty {
    private PlaytestParty() {}

    record Peer(UUID id, Body player, Input input, boolean inArena, long inArenaTicks, long outOfArenaTicks,
                long contactTicks, long hitOpportunities, PlaytestMargin.Sample routeMargin) {}
    record Binding(long group, int slot, UUID target) {}

    static List<Input> neutral(Scenario scenario) {
        return Collections.nCopies(scenario.companions().size(), Input.NEUTRAL);
    }

    static List<Input> decide(Scenario scenario, Step action) {
        var explicit = action.companionInputs().iterator();
        var inputs = new ArrayList<Input>();
        double axis = (action.expectedTick() / 24) % 2 == 0 ? .35 : -.35;
        for (var companion : scenario.companions()) inputs.add(switch (companion.script()) {
            case HOLD -> Input.NEUTRAL;
            case STRAFE_V1 -> new Input(0, axis, 0, false, 0, 0);
            case VERTICAL_V1 -> new Input(0, 0, axis, false, 0, 0);
            case JOINT -> {
                if (action.controller() == Controller.HUMAN) yield Input.NEUTRAL;
                if (!explicit.hasNext()) throw new Failure("INVALID_ACTION", "one input per JOINT companion required");
                yield explicit.next();
            }
        });
        if (explicit.hasNext()) throw new Failure("INVALID_ACTION", "unexpected companion input");
        return List.copyOf(inputs);
    }

    static List<Peer> sample(PlaytestWorld world, List<Input> inputs, List<Peer> previous, PlaytestCollision collisions) {
        var result = new ArrayList<Peer>();
        for (int i = 0; i < inputs.size(); i++) {
            UUID id = playerId(i + 1);
            Body body = world.companions().get(i);
            boolean inside = world.inArena(body);
            var prior = previous.isEmpty() ? null : previous.get(i);
            long opportunities = 0;
            boolean touched = false;
            for (var contact : collisions.contacts()) if (contact.player().equals(id.toString())) {
                touched |= contact.kind().equals("CONTACT");
                if (contact.hitOpportunity()) opportunities++;
            }
            result.add(new Peer(id, body, inputs.get(i), inside,
                    prior == null ? 0 : prior.inArenaTicks() + (inside ? 1 : 0),
                    prior == null ? 0 : prior.outOfArenaTicks() + (inside ? 0 : 1),
                    prior == null ? 0 : prior.contactTicks() + (touched ? 1 : 0),
                    prior == null ? 0 : prior.hitOpportunities() + opportunities, collisions.margin(id)));
        }
        return List.copyOf(result);
    }

    static List<Binding> bindings(List<DanmakuWorldRuntime.GroupSnapshot> groups) {
        return groups.stream().filter(g -> g.targetSlot() >= 0).sorted(Comparator.comparingLong(DanmakuWorldRuntime.GroupSnapshot::id))
                .map(g -> new Binding(g.id(), g.targetSlot(), g.targets().get(g.targetSlot()))).toList();
    }

    static Object observation(UUID id, Body player, Input input, MotionProfile motion, boolean inside,
                              long insideTicks, long outsideTicks, long contacts, long opportunities, String source) {
        return Map.ofEntries(Map.entry("id", id), Map.entry("player", player), Map.entry("input", input), Map.entry("source", source),
                Map.entry("eyes", player.eyes(motion)), Map.entry("aabb", new Box(player.box(motion))), Map.entry("inArena", inside),
                Map.entry("inArenaTicks", insideTicks), Map.entry("outOfArenaTicks", outsideTicks),
                Map.entry("contactTicks", contacts), Map.entry("hitOpportunities", opportunities));
    }
}
