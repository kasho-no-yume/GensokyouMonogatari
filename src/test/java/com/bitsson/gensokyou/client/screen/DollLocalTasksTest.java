package com.bitsson.gensokyou.client.screen;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DollLocalTasksTest {
    @Test void freeCoreGoesToFirstQueuedTaskRegardlessOfListOrder() {
        DollLocalTasks tasks = new DollLocalTasks("");
        while (tasks.idleCount() > 0) {
            assertTrue(tasks.act(tasks.create("Occupant", false, "", 1), "start"));
        }
        var first = tasks.create("First", false, "", 1);
        var second = tasks.create("Second", true, "", 2);
        assertTrue(tasks.act(first, "start"));
        assertTrue(tasks.act(second, "start"));
        assertEquals("queued", first.state());
        assertEquals(0, second.core());

        var occupant = tasks.onCore(1);
        assertTrue(tasks.act(occupant, "pause"));
        assertSame(first, tasks.onCore(1));
        assertEquals(0, occupant.core());
        assertTrue(tasks.act(second, "stop"));
        assertTrue(tasks.act(first, "stop"));
        assertNull(tasks.onCore(1));
        assertEquals(1, tasks.idleCount());
        assertTrue(tasks.act(occupant, "continue"));
        assertSame(occupant, tasks.onCore(1));
    }
}
