package app.qrierr.launcher;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/** Pure workspace paging rules shared by the launcher and unit tests. */
final class WorkspaceLayout {
    static final int DEFAULT_PAGE_CAPACITY = 20;
    /** Legacy default retained for callers and tests that use a uniform grid. */
    static final int PAGE_CAPACITY = DEFAULT_PAGE_CAPACITY;
    static final int MAX_PAGES = 25;

    interface PageLookup {
        int pageFor(String packageName);
    }

    interface PageCapacity {
        int capacityFor(int page);
    }

    private WorkspaceLayout() {}

    static int defaultRowsForPortraitAspect(float heightOverWidth) {
        if (Float.isNaN(heightOverWidth) || Float.isInfinite(heightOverWidth)
                || heightOverWidth <= 0f) return 19;
        int rows = Math.round(19f * heightOverWidth / (19f / 9f));
        return Math.max(1, Math.min(20, rows));
    }

    static int findAvailableSlot(boolean[] occupied, int preferredSlot) {
        if (occupied == null || occupied.length == 0) return -1;
        if (preferredSlot >= 0 && preferredSlot < occupied.length && !occupied[preferredSlot])
            return preferredSlot;
        for (int slot = 0; slot < occupied.length; slot++)
            if (!occupied[slot]) return slot;
        return -1;
    }

    static int findAvailableSlotFromBottomLeft(boolean[] occupied, int columns, int rows) {
        if (occupied == null || columns <= 0 || rows <= 0
                || (long) columns * rows > occupied.length) return -1;
        for (int row = rows - 1; row >= 0; row--) {
            for (int column = 0; column < columns; column++) {
                int slot = row * columns + column;
                if (!occupied[slot]) return slot;
            }
        }
        return -1;
    }

    static int nextPage(int currentPage, int direction, int pageCount, boolean infinite) {
        if (pageCount <= 0) return 0;
        int current = Math.max(0, Math.min(pageCount - 1, currentPage));
        if (direction == 0) return current;
        int next = current + (direction > 0 ? 1 : -1);
        if (infinite && next < 0) return pageCount - 1;
        if (infinite && next >= pageCount) return 0;
        return Math.max(0, Math.min(pageCount - 1, next));
    }

    static int countOnPage(Collection<String> packages, String excludedPackage,
                           int page, PageLookup pageLookup) {
        if (packages == null || pageLookup == null) return 0;
        int count = 0;
        for (String packageName : packages) {
            if (packageName == null || packageName.equals(excludedPackage)) continue;
            if (pageLookup.pageFor(packageName) == page) count++;
        }
        return count;
    }

    static boolean hasCapacity(Collection<String> packages, String excludedPackage,
                               int page, PageLookup pageLookup) {
        return hasCapacity(packages, excludedPackage, page, pageLookup, DEFAULT_PAGE_CAPACITY);
    }

    static boolean hasCapacity(Collection<String> packages, String excludedPackage,
                               int page, PageLookup pageLookup, int capacity) {
        return countOnPage(packages, excludedPackage, page, pageLookup) < Math.max(0, capacity);
    }

    static int findAvailablePage(Set<String> packages, String excludedPackage,
                                 int requestedPage, PageLookup pageLookup) {
        return findAvailablePage(packages, excludedPackage, requestedPage, pageLookup,
            page -> DEFAULT_PAGE_CAPACITY);
    }

    static int findAvailablePage(Set<String> packages, String excludedPackage,
                                 int requestedPage, PageLookup pageLookup, PageCapacity pageCapacity) {
        if (packages == null || pageLookup == null || pageCapacity == null) return -1;
        int start = Math.max(0, Math.min(MAX_PAGES - 1, requestedPage));
        for (int offset = 0; offset < MAX_PAGES; offset++) {
            int candidate = (start + offset) % MAX_PAGES;
            if (hasCapacity(packages, excludedPackage, candidate, pageLookup,
                    pageCapacity.capacityFor(candidate))) return candidate;
        }
        return -1;
    }

    static int insertionIndex(List<String> orderedPackages, int page, PageLookup pageLookup) {
        if (orderedPackages == null || pageLookup == null) return 0;
        int lastOnPage = -1;
        int firstLaterPage = -1;
        for (int i = 0; i < orderedPackages.size(); i++) {
            int assignedPage = pageLookup.pageFor(orderedPackages.get(i));
            if (assignedPage == page) lastOnPage = i;
            else if (assignedPage > page && firstLaterPage < 0) firstLaterPage = i;
        }
        if (lastOnPage >= 0) return lastOnPage + 1;
        return firstLaterPage >= 0 ? firstLaterPage : orderedPackages.size();
    }
}
