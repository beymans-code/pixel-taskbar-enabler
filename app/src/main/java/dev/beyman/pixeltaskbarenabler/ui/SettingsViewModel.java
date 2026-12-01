package dev.beyman.pixeltaskbarenabler.ui;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;

import java.util.ArrayList;
import java.util.List;
import java.util.Stack;

import dev.beyman.pixeltaskbarenabler.utils.UpdateManager;

/**
 * Shared ViewModel holding the draft/saved settings state, undo/redo history, and cached GitHub
 * release info across the home screen and category sub-pages.
 */
public class SettingsViewModel extends ViewModel {

    public interface Listener {
        void onSettingsChanged(
                @NonNull SettingsState draft,
                boolean hasPendingChanges,
                boolean canUndo,
                boolean canRedo
        );
    }

    private SettingsState draftState;
    private SettingsState savedState;
    private final Stack<SettingsState> undoStack = new Stack<>();
    private final Stack<SettingsState> redoStack = new Stack<>();
    private final List<Listener> listeners = new ArrayList<>();
    private UpdateManager.Release cachedWhatsNewRelease;

    public void initIfNeeded(@NonNull SharedPreferences prefsProtected) {
        if (savedState == null) {
            savedState = SettingsState.readFromPrefs(prefsProtected);
        }
        if (draftState == null) {
            draftState = savedState;
        }
    }

    @NonNull
    public SettingsState getDraft() {
        return draftState;
    }

    @NonNull
    public SettingsState getSaved() {
        return savedState;
    }

    public boolean hasPendingChanges() {
        return draftState != null && !draftState.sameAs(savedState);
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public void updateDraft(@NonNull SettingsState next) {
        if (draftState != null && draftState.sameAs(next)) {
            return;
        }
        if (draftState != null) {
            undoStack.push(draftState);
        }
        redoStack.clear();
        draftState = next;
        notifyListeners();
    }

    public void commitSliderDraft(@NonNull SettingsState preDragState, @NonNull SettingsState next) {
        if (preDragState.sameAs(next)) {
            return;
        }
        undoStack.push(preDragState);
        redoStack.clear();
        draftState = next;
        notifyListeners();
    }

    public void undo() {
        if (undoStack.isEmpty()) return;
        if (draftState != null) {
            redoStack.push(draftState);
        }
        draftState = undoStack.pop();
        notifyListeners();
    }

    public void redo() {
        if (redoStack.isEmpty()) return;
        if (draftState != null) {
            undoStack.push(draftState);
        }
        draftState = redoStack.pop();
        notifyListeners();
    }

    public void markSaved(@NonNull SettingsState saved) {
        savedState = saved;
        draftState = saved;
        notifyListeners();
    }

    public void resetToDefaults(@NonNull SettingsState defaults) {
        undoStack.clear();
        redoStack.clear();
        savedState = defaults;
        draftState = defaults;
        notifyListeners();
    }

    public void addListener(@NonNull Listener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
        if (draftState != null) {
            listener.onSettingsChanged(draftState, hasPendingChanges(), canUndo(), canRedo());
        }
    }

    public void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    @Nullable
    public UpdateManager.Release getCachedWhatsNewRelease() {
        return cachedWhatsNewRelease;
    }

    public void setCachedWhatsNewRelease(@Nullable UpdateManager.Release release) {
        this.cachedWhatsNewRelease = release;
    }

    private void notifyListeners() {
        if (draftState == null) return;
        boolean pending = hasPendingChanges();
        boolean undo = canUndo();
        boolean redo = canRedo();
        for (Listener listener : new ArrayList<>(listeners)) {
            listener.onSettingsChanged(draftState, pending, undo, redo);
        }
    }
}
