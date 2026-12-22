// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.uicomponents;

import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

/** What a screen reader finds on a view: its own actions by their label. */
public final class A11yActions {

    private A11yActions() {
    }

    /** @return the labels of the view's own actions, in order */
    public static List<String> labels(View view) {
        final List<String> labels = new ArrayList<>();
        for (AccessibilityNodeInfo.AccessibilityAction action : view.createAccessibilityNodeInfo().getActionList()) {
            if (action.getLabel() != null) {
                labels.add(action.getLabel().toString());
            }
        }
        return labels;
    }

    /** @return whether the action was there and done */
    public static boolean perform(View view, String label) {
        for (AccessibilityNodeInfo.AccessibilityAction action : view.createAccessibilityNodeInfo().getActionList()) {
            if (action.getLabel() != null && label.contentEquals(action.getLabel())) {
                return view.performAccessibilityAction(action.getId(), null);
            }
        }
        return false;
    }
}
