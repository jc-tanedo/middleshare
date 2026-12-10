package dev.middleshare;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

/** Thin Share Entry shell for public image/link shares and core-to-addon handoff. */
public class ShareActivity extends SheetActivity implements ConversionJob.Listener {
    private static final int REQUEST_SHARE = 20;

    private ShareSheetUi ui;
    private ConversionJob job;
    private ComponentName destination;
    private String pendingVideoLink;
    private boolean resumed;
    private boolean sharing;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        Intent incoming = getIntent();
        if (BuildConfig.VIDEO_TOOLS
                && Intent.ACTION_SEND.equals(incoming.getAction())
                && incoming.getType() != null
                && incoming.getType().startsWith("video/")) {
            try {
                Object stream = incoming.getParcelableExtra(Intent.EXTRA_STREAM);
                android.net.Uri uri =
                        stream instanceof android.net.Uri ? (android.net.Uri) stream : null;
                if (uri == null
                        && incoming.getClipData() != null
                        && incoming.getClipData().getItemCount() == 1)
                    uri = incoming.getClipData().getItemAt(0).getUri();
                if (uri == null
                        || !"content".equals(uri.getScheme())
                        || uri.getAuthority() == null
                        || uri.getAuthority().contains("@")
                        || (getPackageName() + ".files").equals(uri.getAuthority()))
                    throw new IllegalArgumentException("Invalid attachment");
                startActivity(
                        new Intent()
                                .setClassName(this, "dev.middleshare.VideoEditorActivity")
                                .setData(uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            } catch (RuntimeException invalid) {
                Toast.makeText(this, "Share one readable video attachment.", Toast.LENGTH_LONG)
                        .show();
            }
            finish();
            return;
        }
        ui = new ShareSheetUi(this);
        if (state != null) {
            String saved = state.getString("favorite");
            destination = saved == null ? null : ComponentName.unflattenFromString(saved);
            if (state.getBoolean("dispatched")) {
                finish();
                return;
            }
        }
        Object retained = getLastCustomNonConfigurationInstance();
        if (retained instanceof ConversionJob) {
            job = (ConversionJob) retained;
            ui.setDestination(this, destination);
            ui.configureImageActions(this, v -> cancelShare());
            return;
        }
        ShareRouter.Decision decision =
                ShareRouter.route(this, entry(), getIntent(), BuildConfig.VIDEO_TOOLS);
        switch (decision.kind) {
            case IMAGE_CONVERSION:
                if (decision.notifyMissingFavorite) {
                    Toast.makeText(this, R.string.favorite_not_set, Toast.LENGTH_LONG).show();
                }
                destination = decision.destination;
                ui.setDestination(this, destination);
                job =
                        new ConversionJob(
                                getApplicationContext(),
                                decision.images,
                                FavoriteProfile.options(this, destination));
                ui.configureImageActions(this, v -> cancelShare());
                break;
            case CLEAN_LINK:
                if (!OutgoingShareDispatcher.dispatchText(
                        this, decision.videoLink, decision.destination, 0)) {
                    Toast.makeText(this, R.string.no_share_app, Toast.LENGTH_LONG).show();
                }
                finish();
                return;
            case ADDON_HANDOFF:
                pendingVideoLink = decision.videoLink;
                try {
                    startActivity(decision.intent);
                    finish();
                    return;
                } catch (ActivityNotFoundException | SecurityException ignored) {
                    showAddonPrompt();
                }
                break;
            case ADDON_INSTALL_REQUIRED:
                pendingVideoLink = decision.videoLink;
                showAddonPrompt();
                break;
            case QUALITY_CONFIRMATION:
                startActivity(decision.intent);
                finish();
                break;
            case ERROR:
            default:
                ui.showError(this, decision.error, v -> cancelShare());
                break;
        }
    }

    protected ShareRouter.Entry entry() {
        return ShareRouter.Entry.PUBLIC_SHARE;
    }

    private void showAddonPrompt() {
        View.OnClickListener onClean =
                pendingVideoLink == null ? null : v -> shareCleanLink(pendingVideoLink);
        ui.showAddonPrompt(this, v -> retryAddonHandoff(), onClean);
        VideoAddon.prompt(this, this::retryAddonHandoff);
    }

    private void shareCleanLink(String link) {
        if (!OutgoingShareDispatcher.dispatchText(this, LinkCleaner.clean(link), 0)) {
            Toast.makeText(this, R.string.no_share_app, Toast.LENGTH_LONG).show();
        }
        finish();
    }

    private void retryAddonHandoff() {
        ShareRouter.Decision decision =
                ShareRouter.route(this, entry(), getIntent(), BuildConfig.VIDEO_TOOLS);
        if (decision.videoLink != null) pendingVideoLink = decision.videoLink;
        if (decision.kind == ShareRouter.Decision.Kind.ADDON_HANDOFF) {
            try {
                startActivity(decision.intent);
                finish();
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                /* Re-prompt below. */
            }
        }
        showAddonPrompt();
    }

    private void cancelShare() {
        if (job != null) job.cancel();
        finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (job != null) job.attach(this);
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (job != null) job.detach(this);
        super.onPause();
    }

    @Override
    public Object onRetainCustomNonConfigurationInstance() {
        return job;
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("dispatched", sharing || (job != null && job.dispatched));
        state.putString("favorite", destination == null ? null : destination.flattenToString());
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onDestroy() {
        if (job != null) {
            job.detach(this);
            if (!isChangingConfigurations()) job.cancel();
        }
        super.onDestroy();
    }

    @Override
    public void onProgress(int current, int total) {
        ui.progress.setText(
                total > 1
                        ? getString(R.string.preparing_batch, current, total)
                        : getString(R.string.preparing_image));
    }

    @Override
    public void onComplete(ConversionJob result) {
        if (result.dispatched || sharing || isFinishing() || !resumed || ui.isShowingError()) {
            return;
        }
        if (result.error != null) {
            ui.showError(this, result.error, v -> cancelShare());
            return;
        }
        if (result.outputs.isEmpty()) {
            ui.showError(this, "There are no files to share.", v -> cancelShare());
            return;
        }
        OutgoingShareDispatcher.Outcome outcome =
                OutgoingShareDispatcher.dispatch(
                        this, result.outputs, destination, null, REQUEST_SHARE);
        if (outcome == OutgoingShareDispatcher.Outcome.FAILED) {
            ui.showError(this, "No app is available to receive this file.", v -> cancelShare());
            return;
        }
        if (outcome == OutgoingShareDispatcher.Outcome.CHOOSER) destination = null;
        sharing = true;
        result.dispatched = true;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SHARE) finish();
    }
}
