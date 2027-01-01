package net.kdt.pojavlaunch;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

public class FatalErrorActivity extends AppCompatActivity {

    /** Projects fork: in the app's language on Android 12 and older too (13+ has the app locale). */
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(net.kdt.pojavlaunch.utils.LocaleUtils.setLocale(newBase));
    }

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		
		Bundle extras = getIntent().getExtras();
		if(extras == null) {
			finish();
			return;
		}
		Throwable throwable = (Throwable) extras.getSerializable("throwable");
		final String stackTrace = throwable != null ? Tools.printToString(throwable) : "<null>";
		// Projects fork: one sentence and what the player can do; upstream filled the screen with the stack trace,
		// which "Kaydı Kopyalayın" still takes along (latestcrash.txt holds it too).
		new AlertDialog.Builder(this)
			.setMessage(R.string.projects_app_closed)
			.setPositiveButton(R.string.projects_app_open_again, (p1, p2) -> {
				startActivity(new Intent(FatalErrorActivity.this, LauncherActivity.class));
				finish();
			})
			.setNegativeButton(R.string.projects_close, (p1, p2) -> finish())
			.setNeutralButton(R.string.projects_app_copy_log, (p1, p2) -> {
				ClipboardManager mgr = (ClipboardManager) FatalErrorActivity.this.getSystemService(CLIPBOARD_SERVICE);
				mgr.setPrimaryClip(ClipData.newPlainText("error", stackTrace));

				finish();
			})
			.setCancelable(false)
			.show();
	}

	public static void showError(Context ctx, String savePath, boolean storageAllow, Throwable th) {
		Intent fatalErrorIntent = new Intent(ctx, FatalErrorActivity.class);
		fatalErrorIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
		fatalErrorIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		fatalErrorIntent.putExtra("throwable", th);
		fatalErrorIntent.putExtra("savePath", savePath);
		fatalErrorIntent.putExtra("storageAllow", storageAllow);
		ctx.startActivity(fatalErrorIntent);
	}
}
