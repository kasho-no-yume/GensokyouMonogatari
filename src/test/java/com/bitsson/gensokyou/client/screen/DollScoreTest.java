package com.bitsson.gensokyou.client.screen;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DollScoreTest {
    @Test void moveOutOfLoopThenDeleteOneOfTwoIdenticalSteps(){
        var score=new DollScore("");var loop=score.add("repeat",score.rows().getLast());
        var first=score.add("wait",score.rows().get(1));
        var other=score.add("wait",score.rows().get(2));
        assertTrue(score.move(score.locate(other),score.rows().getLast()));
        assertSame(first,loop.getAsJsonArray("body").get(0));
        score.remove(score.locate(other));
        assertSame(first,loop.getAsJsonArray("body").get(0));
        assertEquals(1,score.doc.getAsJsonArray("steps").size());
        score.undo();assertEquals(2,score.doc.getAsJsonArray("steps").size());
    }
    @Test void cannotDropLoopOnItsOwnEmptyBody(){
        var score=new DollScore("");var loop=score.add("repeat",score.rows().getLast());
        assertFalse(score.move(score.locate(loop),score.rows().get(1)));
        assertTrue(loop.getAsJsonArray("body").isEmpty());
    }
}
