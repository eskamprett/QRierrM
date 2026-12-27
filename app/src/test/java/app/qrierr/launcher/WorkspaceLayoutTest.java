package app.qrierr.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

public class WorkspaceLayoutTest {
    @Test public void defaultGridRowsFollowPortraitDeviceAspectRatio() {
        assertEquals(19, WorkspaceLayout.defaultRowsForPortraitAspect(19f / 9f));
        assertEquals(20, WorkspaceLayout.defaultRowsForPortraitAspect(20f / 9f));
        assertEquals(12, WorkspaceLayout.defaultRowsForPortraitAspect(4f / 3f));
        assertEquals(1, WorkspaceLayout.defaultRowsForPortraitAspect(0.01f));
        assertEquals(20, WorkspaceLayout.defaultRowsForPortraitAspect(8f));
        assertEquals(19, WorkspaceLayout.defaultRowsForPortraitAspect(Float.NaN));
    }

    @Test public void pageCapacityCountsOnlyTheTargetPageAndExcludesMovedApp() {
        Set<String> pinned = new HashSet<>();
        Map<String, Integer> pages = new HashMap<>();
        for (int i = 0; i < 20; i++) {
            String name = "app." + i;
            pinned.add(name);
            pages.put(name, 2);
        }
        pinned.add("app.other");
        pages.put("app.other", 1);

        WorkspaceLayout.PageLookup lookup = name -> pages.getOrDefault(name, 0);
        assertFalse(WorkspaceLayout.hasCapacity(pinned, null, 2, lookup));
        assertTrue(WorkspaceLayout.hasCapacity(pinned, "app.0", 2, lookup));
        assertEquals(19, WorkspaceLayout.countOnPage(pinned, "app.0", 2, lookup));
    }

    @Test public void availablePageSearchWrapsAndRespectsTheTwentyFivePageLimit() {
        Set<String> pinned = new HashSet<>();
        Map<String, Integer> pages = new HashMap<>();
        for (int page = 0; page < WorkspaceLayout.MAX_PAGES; page++) {
            for (int slot = 0; slot < WorkspaceLayout.PAGE_CAPACITY; slot++) {
                String name = "app." + page + "." + slot;
                pinned.add(name);
                pages.put(name, page);
            }
        }
        WorkspaceLayout.PageLookup lookup = name -> pages.get(name);
        assertEquals(-1, WorkspaceLayout.findAvailablePage(pinned, null, 0, lookup));

        pinned.remove("app.0.0");
        assertEquals(0, WorkspaceLayout.findAvailablePage(pinned, null, 24, lookup));
    }

    @Test public void slotFallbackFindsEarlierFreeCellAfterPreferredSlotCollision() {
        assertEquals(0, WorkspaceLayout.findAvailableSlot(new boolean[]{false, true, true, true}, 3));
        assertEquals(2, WorkspaceLayout.findAvailableSlot(new boolean[]{true, true, false}, 2));
        assertEquals(-1, WorkspaceLayout.findAvailableSlot(new boolean[]{true, true}, 1));
    }

    @Test public void bottomLeftPlacementPrefersLowestRowThenMovesRight() {
        assertEquals(3, WorkspaceLayout.findAvailableSlotFromBottomLeft(
            new boolean[]{false, false, false, false, true, true}, 3, 2));
        assertEquals(4, WorkspaceLayout.findAvailableSlotFromBottomLeft(
            new boolean[]{false, false, false, true, false, true}, 3, 2));
        assertEquals(0, WorkspaceLayout.findAvailableSlotFromBottomLeft(
            new boolean[]{false, true, true, true, true, true}, 3, 2));
        assertEquals(-1, WorkspaceLayout.findAvailableSlotFromBottomLeft(
            new boolean[]{true, true, true, true, true, true}, 3, 2));
    }

    @Test public void infinitePageNavigationWrapsAtBothEnds() {
        assertEquals(3, WorkspaceLayout.nextPage(0, -1, 4, true));
        assertEquals(0, WorkspaceLayout.nextPage(3, 1, 4, true));
        assertEquals(1, WorkspaceLayout.nextPage(0, 1, 4, true));
    }

    @Test public void boundedPageNavigationStopsAtBothEnds() {
        assertEquals(0, WorkspaceLayout.nextPage(0, -1, 4, false));
        assertEquals(3, WorkspaceLayout.nextPage(3, 1, 4, false));
        assertEquals(2, WorkspaceLayout.nextPage(2, 0, 4, true));
    }

    @Test public void perPageCapacityCanDifferAcrossWorkspacePages() {
        Set<String> pinned = new HashSet<>(Arrays.asList("a", "b", "c", "d", "e"));
        Map<String, Integer> pages = new HashMap<>();
        pages.put("a", 0);
        pages.put("b", 0);
        pages.put("c", 1);
        pages.put("d", 1);
        pages.put("e", 1);
        WorkspaceLayout.PageLookup lookup = name -> pages.get(name);
        WorkspaceLayout.PageCapacity capacity = page -> page == 0 ? 2 : 4;

        assertFalse(WorkspaceLayout.hasCapacity(pinned, null, 0, lookup, capacity.capacityFor(0)));
        assertTrue(WorkspaceLayout.hasCapacity(pinned, "a", 0, lookup, capacity.capacityFor(0)));
        assertTrue(WorkspaceLayout.hasCapacity(pinned, null, 1, lookup, capacity.capacityFor(1)));
    }

    @Test public void availablePageSearchUsesEachPagesOwnCapacity() {
        Set<String> pinned = new HashSet<>();
        Map<String, Integer> pages = new HashMap<>();
        WorkspaceLayout.PageCapacity capacity = page -> page == 0 ? 2 : 3;
        for (int i = 0; i < 2; i++) {
            String name = "zero." + i;
            pinned.add(name);
            pages.put(name, 0);
        }
        for (int i = 0; i < 3; i++) {
            String name = "one." + i;
            pinned.add(name);
            pages.put(name, 1);
        }
        WorkspaceLayout.PageLookup lookup = name -> pages.get(name);
        assertEquals(2, WorkspaceLayout.findAvailablePage(pinned, null, 0, lookup, capacity));
    }

    @Test public void insertionFollowsTheLastShortcutOnItsPageNotAnArbitraryPageOffset() {
        List<String> order = new ArrayList<>(Arrays.asList("a", "b", "c", "d"));
        Map<String, Integer> pages = new HashMap<>();
        pages.put("a", 0);
        pages.put("b", 1);
        pages.put("c", 0);
        pages.put("d", 2);
        WorkspaceLayout.PageLookup lookup = name -> pages.get(name);

        assertEquals(3, WorkspaceLayout.insertionIndex(order, 0, lookup));
        assertEquals(2, WorkspaceLayout.insertionIndex(order, 1, lookup));
        assertEquals(4, WorkspaceLayout.insertionIndex(order, 3, lookup));
    }
}
