package dev.middleshare;

/** Public Favorite Share Entry; provenance forces locally saved Favorite only. */
public final class FavoriteShareActivity extends ShareActivity {
    @Override
    protected ShareRouter.Entry entry() {
        return ShareRouter.Entry.CORE_FAVORITE_SHORTCUT;
    }
}
