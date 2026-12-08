package dev.middleshare;

/** Signature-protected Share Entry from MiddleShare's Favorite shortcut. */
public final class FavoriteVideoActivity extends VideoDownloadActivity {
    @Override
    protected ShareRouter.Entry entry() {
        return ShareRouter.Entry.SIGNED_FAVORITE_VIDEO;
    }
}
