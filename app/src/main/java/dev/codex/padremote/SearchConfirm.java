package dev.codex.padremote;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class SearchConfirm {
    private static final String PACKAGE = "com.heytap.quicksearchbox";
    private static final String ID = PACKAGE + ":id/";
    private final AccessibilityService service;

    SearchConfirm(AccessibilityService service) {
        this.service = service;
    }

    boolean isActive() {
        AccessibilityNodeInfo root = activeSearch();
        if (root == null) return false;
        root.recycle();
        return true;
    }

    // An empty query can continue through the normal voice-input path.
    boolean openResult() {
        AccessibilityNodeInfo root = activeSearch();
        if (root == null) return true;
        try {
            String query = searchQuery(root);
            if (query.isEmpty()) return false;
            Set<String> installed = installedMatches(query);
            if (installed.size() != 1 || !clickLocalRow(root, query)) {
                Toast.makeText(service, "没有明确可打开的本机应用", Toast.LENGTH_SHORT).show();
                Log.i(RemoteService.TAG, "search confirmation had no unambiguous local result");
            } else {
                Log.i(RemoteService.TAG, "search opened " + installed.iterator().next());
            }
            return true;
        } finally {
            root.recycle();
        }
    }

    private AccessibilityNodeInfo activeSearch() {
        AccessibilityNodeInfo active = service.getRootInActiveWindow();
        if (active != null) {
            CharSequence owner = active.getPackageName();
            if (PACKAGE.contentEquals(owner == null ? "" : owner)) return active;
            active.recycle();
        }

        AccessibilityNodeInfo found = null;
        for (AccessibilityWindowInfo window : service.getWindows()) {
            try {
                if (found != null || window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION
                        || (!window.isFocused() && !window.isActive())) continue;
                AccessibilityNodeInfo root = window.getRoot();
                if (root == null) continue;
                CharSequence owner = root.getPackageName();
                if (PACKAGE.contentEquals(owner == null ? "" : owner)) found = root;
                else root.recycle();
            } finally {
                window.recycle();
            }
        }
        return found;
    }

    private static String searchQuery(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> editors = root.findAccessibilityNodeInfosByViewId(ID + "search_box");
        try {
            for (AccessibilityNodeInfo editor : editors) {
                if (editor.isVisibleToUser() && editor.isEditable() && !editor.isShowingHintText()) {
                    String query = normalized(editor.getText());
                    if (!query.equals("搜索本机和全网内容")) return query;
                }
            }
            return "";
        } finally {
            recycle(editors);
        }
    }

    private Set<String> installedMatches(String query) {
        PackageManager manager = service.getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Set<String> matches = new HashSet<>();
        for (ResolveInfo info : manager.queryIntentActivities(launcher, 0)) {
            if (info.activityInfo != null && normalized(info.loadLabel(manager)).equals(query)) {
                matches.add(info.activityInfo.packageName);
            }
        }
        return matches;
    }

    private static boolean clickLocalRow(AccessibilityNodeInfo root, String query) {
        List<AccessibilityNodeInfo> lists = root.findAccessibilityNodeInfosByViewId(ID + "tab_fragment_rv");
        AccessibilityNodeInfo best = null;
        AccessibilityNodeInfo local = null;
        boolean ambiguousBest = false;
        boolean ambiguousLocal = false;
        try {
            for (AccessibilityNodeInfo list : lists) {
                if (!list.isVisibleToUser()) continue;
                String section = "";
                for (int i = 0; i < list.getChildCount(); i++) {
                    AccessibilityNodeInfo row = list.getChild(i);
                    if (row == null) continue;
                    boolean retained = false;
                    try {
                        String heading = heading(row);
                        if (!heading.isEmpty()) section = heading;
                        if (!safeRow(row, query)) continue;
                        if (section.equals("最佳搜索结果")) {
                            if (best == null) { best = row; retained = true; }
                            else ambiguousBest = true;
                        } else if (section.equals("本机应用")) {
                            if (local == null) { local = row; retained = true; }
                            else ambiguousLocal = true;
                        }
                    } finally {
                        if (!retained) row.recycle();
                    }
                }
            }
            if (best != null) return !ambiguousBest && best.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            return local != null && !ambiguousLocal && local.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        } finally {
            if (best != null) best.recycle();
            if (local != null) local.recycle();
            recycle(lists);
        }
    }

    private static String heading(AccessibilityNodeInfo row) {
        List<AccessibilityNodeInfo> titles = row.findAccessibilityNodeInfosByViewId(ID + "tv_card_header_title");
        try {
            for (AccessibilityNodeInfo title : titles) {
                if (title.isVisibleToUser()) return normalized(title.getText());
            }
            return "";
        } finally {
            recycle(titles);
        }
    }

    private static boolean safeRow(AccessibilityNodeInfo row, String query) {
        if (!row.isClickable() || !row.isEnabled() || !row.isVisibleToUser()
                || !(ID + "root").equals(row.getViewIdResourceName())) return false;
        List<AccessibilityNodeInfo> titles = row.findAccessibilityNodeInfosByViewId(ID + "tv_line_only_one");
        try {
            return titles.size() == 1 && titles.get(0).isVisibleToUser()
                    && normalized(titles.get(0).getText()).equals(query);
        } finally {
            recycle(titles);
        }
    }

    private static String normalized(CharSequence value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replaceFirst("[\\s。！？!?，、,]+$", "")
                .trim().toLowerCase(Locale.ROOT);
    }

    private static void recycle(List<AccessibilityNodeInfo> nodes) {
        for (AccessibilityNodeInfo node : nodes) node.recycle();
    }
}
