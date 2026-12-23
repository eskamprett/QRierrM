package app.qrierr.launcher;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/** Pure workspace paging rules shared by the launcher and unit tests. */
final class WorkspaceLayout {
    static final int PAGE_CAPACITY = 20;
    static final int MAX_PAGES = 25;

    interface PageLookup {
        int pageFor(String packageName);
    }

    private WorkspaceLayout() {}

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
        return countOnPage(packages, excludedPackage, page, pageLookup) < PAGE_CAPACITY;
    }

    static int findAvailablePage(Set<String> packages, String excludedPackage,
                                 int requestedPage, PageLookup pageLookup) {
        if (packages == null || pageLookup == null) return -1;
        int start = Math.max(0, Math.min(MAX_PAGES - 1, requestedPage));
        for (int offset = 0; offset < MAX_PAGES; offset++) {
            int candidate = (start + offset) % MAX_PAGES;
            if (hasCapacity(packages, excludedPackage, candidate, pageLookup)) return candidate;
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
