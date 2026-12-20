package app.closedroom.audiolab.test;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** Exercise the packaged synthetic asset only, without host access to media or the screen. */
public final class LabSmoke extends Instrumentation {
    private Activity activity;
    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }

    private View find(View v, String text) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(text)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), text);
                if (result != null) return result;
            }
        }
        return null;
    }

    private void expect(String text, boolean click) {
        long end = SystemClock.elapsedRealtime() + 30000;
        boolean[] found = {false};
        do {
            runOnMainSync(() -> {
                View view = find(activity.getWindow().getDecorView(), text);
                found[0] = view != null && (!click || view.performClick());
            });
            if (found[0]) return;
            SystemClock.sleep(120);
        } while (SystemClock.elapsedRealtime() < end);
        throw new AssertionError(text);
    }

    @Override public void onStart() {
        Bundle report = new Bundle();
        int result = Activity.RESULT_CANCELED;
        try {
            activity = startActivitySync(new Intent(Intent.ACTION_MAIN)
                .setClassName("app.closedroom.audiolab4", "app.closedroom.audiolab.Lab")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            expect("Registrazione telefonica sospesa", false);
            runOnMainSync(() -> {
                if (find(activity.getWindow().getDecorView(), "Registra in vivavoce") != null)
                    throw new AssertionError("Unsafe microphone trial available");
            });
            expect("Controlla Bluetooth", true);
            expect("Audio telefonata non accessibile", false);
            expect("Torna al laboratorio", true);
            expect("Prova con due toni", true);
            expect("4.000 s", false);
            expect("50% silenzio", false);
            expect("Pronto per l’ascolto", false);
            expect("Solo sinistro", true);
            expect("Pausa / Riprendi", true);
            expect("Solo destro", true);
            expect("Calcola scarto", true);
            expect("Scarto   0 ms", false);
            expect("Chiudi file", true);
            expect("Apri audio locale", false);
            report.putString("result", "LAB_FIXTURE_OK");
            result = Activity.RESULT_OK;
        } catch (Throwable t) {
            report.putString("failure", t instanceof AssertionError ? t.getMessage() : t.getClass().getName());
        } finally {
            if (activity != null) runOnMainSync(activity::finish);
            finish(result, report);
        }
    }
}
