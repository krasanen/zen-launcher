package fr.neamar.kiss.forwarder;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.PointF;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.provider.ContactsContract;
import android.util.Log;
import android.view.DragEvent;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.Gravity;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import fr.neamar.kiss.BuildConfig;
import fr.neamar.kiss.DataHandler;
import fr.neamar.kiss.KissApplication;
import fr.neamar.kiss.MainActivity;
import fr.neamar.kiss.R;
import fr.neamar.kiss.db.DBHelper;
import fr.neamar.kiss.pojo.Pojo;
import fr.neamar.kiss.pojo.ShortcutPojo;
import fr.neamar.kiss.result.AppResult;
import fr.neamar.kiss.result.ContactsResult;
import fr.neamar.kiss.result.Result;
import fr.neamar.kiss.result.ShortcutsResult;
import fr.neamar.kiss.ui.ListPopup;
import fr.neamar.kiss.ui.ShapedContactBadge;

public class Favorites extends Forwarder implements View.OnClickListener, View.OnLongClickListener, View.OnTouchListener, View.OnDragListener {
    private static final String TAG = Favorites.class.getSimpleName();

    // Package used by Android when an Intent can be matched with more than one app
    public static final String DEFAULT_RESOLVER = "com.android.internal.app.ResolverActivity";

    private static final int[] HOME_SIZES_DP = {48, 58, 76, 96};
    private FrameLayout home;
    private View draggedImage;
    private float downX;
    private float downY;

    Favorites(MainActivity mainActivity) {
        super(mainActivity);
    }

    void onCreate() {
        if (isExternalFavoriteBarEnabled()) {
            mainActivity.favoritesBar = mainActivity.findViewById(R.id.externalFavoriteBar);
            // Hide the embedded bar
            mainActivity.findViewById(R.id.embeddedFavoritesBar).setVisibility(View.INVISIBLE);
        } else {
            mainActivity.favoritesBar = mainActivity.findViewById(R.id.embeddedFavoritesBar);
            // Hide the external bar
            mainActivity.findViewById(R.id.externalFavoriteBar).setVisibility(View.GONE);
        }

        home = mainActivity.findViewById(R.id.homeFavorites);
        home.setOnDragListener(this);
        mainActivity.favoritesBar.setOnDragListener(this);
        ViewCompat.setOnApplyWindowInsetsListener(home, (view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            home.setPadding(insets.left, insets.top, insets.right, 0);
            return windowInsets;
        });
        home.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            for (int i = 0; i < home.getChildCount(); i++)
                positionHomeItem(home.getChildAt(i));
        });

        if (prefs.getBoolean("firstRun", true)) {
            if (BuildConfig.DEBUG) Log.d(TAG,"firstRun");
            // It is the first run. Make sure this is not an update by checking if history is empty
            if (DBHelper.getHistoryLength(mainActivity) == 0) {
                new ResolveAndAddDefaultsToFavoritesTask().execute();
                checkBarCodeReaderStatus();
            }
            // set flag to false
            prefs.edit().putBoolean("firstRun", false).apply();
        }
    }

    private class ResolveAndAddDefaultsToFavoritesTask extends AsyncTask<Void, Void, String[]> {

        @Override
        protected String[] doInBackground(Void... params) {
            return addDefaultAppsToFavs();
        }

        @Override
        protected void onPostExecute(String[] favorites) {
            if (favorites != null) {
                DataHandler dataHandler =  KissApplication.getApplication(mainActivity).getDataHandler();
                for (String favorite : favorites) {
                    if (dataHandler!= null)
                        dataHandler.addToFavorites(favorite);
                }
            }
        }
    }


    private void checkBarCodeReaderStatus() {
        // Zen barcode reader
        String id = "setting://com.zmengames.zenlauncher.barcode_reader";
        DataHandler dataHandler = KissApplication.getApplication(mainActivity).getDataHandler();
        int pos = dataHandler.getFavoritePosition(id);
        if (BuildConfig.DEBUG) Log.d(TAG,"pos:"+pos);
        if (dataHandler.getFavoritePosition(id) == -1) {
            KissApplication.getApplication(mainActivity).getDataHandler().addToFavorites(id);
        }
    }

    private DataHandler dataHandler() {
        return KissApplication.getApplication(mainActivity).getDataHandler();
    }

    void onFavoriteChange() {
        if (draggedImage != null) return; // Rebind after the drag ends.
        int dockCount = 0;
        int homeCount = 0;
        DataHandler data = dataHandler();
        for (Pojo pojo : data.getFavorites()) {
            PointF position = data.getHomeFavoritePosition(pojo.getFavoriteId());
            ViewGroup parent = position == null ? mainActivity.favoritesBar : home;
            int index = position == null ? dockCount++ : homeCount++;
            View layout = parent.getChildAt(index);
            if (layout == null) {
                layout = LayoutInflater.from(mainActivity).inflate(R.layout.favorite_item, parent, false);
                if (parent == home) {
                    parent.addView(layout, new FrameLayout.LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
                } else {
                    parent.addView(layout);
                }
                ImageView icon = layout.findViewById(R.id.favorite_item_image);
                icon.setOnTouchListener(this);
                icon.setOnClickListener(this);
                icon.setOnLongClickListener(this);
                icon.setFocusable(true);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                listenForBadgeLayout(layout.findViewById(R.id.fav_item_badge_count), icon);
                listenForBadgeLayout(layout.findViewById(R.id.fav_item_notification_count), icon);
            }
            if (position != null) {
                int size = homeSizePx(pojo.getFavoriteId());
                ViewGroup.LayoutParams params = layout.getLayoutParams();
                if (params.width != size || params.height != size) {
                    params.width = size;
                    params.height = size;
                    layout.setLayoutParams(params);
                }
                layout.setTag(position);
                positionHomeItem(layout);
            }
            bindFavorite(layout, pojo);
        }

        mainActivity.favoritesBar.removeViews(dockCount, mainActivity.favoritesBar.getChildCount() - dockCount);
        home.removeViews(homeCount, home.getChildCount() - homeCount);
    }

    private void bindFavorite(View layout, Pojo pojo) {
        ImageView image = layout.findViewById(R.id.favorite_item_image);
        image.setTag(pojo);
        image.clearColorFilter();
        TextView textView = layout.findViewById(R.id.favorite_item_text);
        boolean favbarAppNames = prefs.getBoolean("enable-favbar-appnames", true);
        Result result = Result.fromPojo(mainActivity, pojo);
        Drawable drawable = result.getDrawable(mainActivity);
        if (drawable != null) {
            if (result instanceof ContactsResult) {
                drawable = ShapedContactBadge.getShapedDrawable(image.getContext(), drawable);
            }
            image.setImageDrawable(drawable);
        } else {
            if (result instanceof AppResult) {
                image.setImageResource(android.R.drawable.sym_def_app_icon);
            } else if (result instanceof ShortcutsResult) {
                image.setImageResource(R.drawable.ic_open_in_browser_24px);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    image.setColorFilter(mainActivity.getColor(R.color.zenlauncher));
                }
            } else {
                image.setImageDrawable(result.getFavoriteDrawable(image.getContext(), image));
            }
        }
        if (favbarAppNames) {
            image.setPadding(10,0,10,0);
            textView.setVisibility(View.VISIBLE);
            int size;
            try {
                size = Integer.parseInt(prefs.getString("favorite-text-size", "12"));
            } catch (NumberFormatException e){
                size = 12;
            }
            textView.setTextSize(size);
            textView.setHeight(size);
            if (pojo instanceof ShortcutPojo){
                String name = pojo.getName().replaceFirst("https://","");
                name = name.replaceFirst("www.","");
                textView.setText(name);
            } else {
                textView.setText(pojo.getName());
            }

        } else {
            if (isExternalFavoriteBarEnabled()) {
                image.setPadding(10, 0, 10, 25);
            } else {
                image.setPadding(10, 10, 10, 10);
            }
            textView.setVisibility(View.GONE);
        }
        image.setVisibility(View.VISIBLE);
        image.setContentDescription(pojo.getName());
        TextView badgeView = layout.findViewById(R.id.fav_item_badge_count);
        badgeView.setVisibility(pojo.getBadgeCount() > 0 ? View.VISIBLE : View.GONE);
        badgeView.setText(pojo.getBadgeText());
        TextView notificationView = layout.findViewById(R.id.fav_item_notification_count);
        notificationView.setVisibility(pojo.getNotificationCount() > 0 ? View.VISIBLE : View.GONE);

        if (result instanceof AppResult) {
            String packageName = ((AppResult) result).getPackageName();
            notificationView.setTag(packageName);
        } else if (result instanceof ContactsResult) {
            notificationView.setTag(pojo.getNotificationPackage() + pojo.getName());
        } else {
            notificationView.setTag(null);
        }
    }

    private void positionHomeItem(View item) {
        PointF position = (PointF) item.getTag();
        int width = home.getWidth() - home.getPaddingLeft() - home.getPaddingRight();
        item.setTranslationX(position.x * Math.max(0, width - item.getLayoutParams().width));
        item.setTranslationY(position.y * Math.max(0, home.getHeight() - home.getPaddingTop() - item.getLayoutParams().height));
    }

    private void listenForBadgeLayout(View badge, ImageView image) {
        badge.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (image.getDrawable() == null) return;
            int[] offset = getBitmapOffset(image);
            if (isExternalFavoriteBarEnabled()) {
                badge.setX(offset[2] - badge.getWidth());
                if (badge.getId() == R.id.fav_item_badge_count)
                    badge.setY(offset[3] - badge.getHeight());
            } else {
                badge.setX(offset[2] - badge.getWidth() / 2f);
            }
        });
    }

    public static int[] getBitmapOffset(ImageView img) {
        int[] offset = new int[4];
        float[] values = new float[9];
        Matrix m = img.getImageMatrix();
        m.getValues(values);
        offset[0] = (int) values[Matrix.MTRANS_Y];
        offset[1] = (int) values[Matrix.MTRANS_X];

        offset[2] = offset[1] + (int) (values[Matrix.MSCALE_X]*img.getDrawable().getIntrinsicWidth());
        offset[3] = offset[0] + (int) (values[Matrix.MSCALE_Y]*img.getDrawable().getIntrinsicHeight());


        return offset;
    }
    void updateHomeVisibility() {
        boolean visible = draggedImage != null || (!mainActivity.isViewingAllApps()
                && mainActivity.searchEditText.length() == 0 && mainActivity.adapter.isEmpty());
        home.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    void updateSearchRecords(String query) {
        updateHomeVisibility();
        if (query.isEmpty()) {
            mainActivity.favoritesBar.setVisibility(View.VISIBLE);
        } else {
            mainActivity.favoritesBar.setVisibility(View.GONE);
        }
    }

    void onDataSetChanged() {
        updateHomeVisibility();
        // Do not display the external bar when viewing all apps
        if(mainActivity.isViewingAllApps() && isExternalFavoriteBarEnabled()) {
            mainActivity.favoritesBar.setVisibility(View.GONE);
        }
    }

    /**
     * On first run, fill the favorite bar with sensible defaults
     */
    private String[] addDefaultAppsToFavs() {
        List<String> defaultApps = new ArrayList<>();
        {
            //Default phone call app
            Intent phoneIntent = new Intent(Intent.ACTION_DIAL);
            phoneIntent.setData(Uri.parse("tel:0000"));
            ResolveInfo resolveInfo = mainActivity.getPackageManager().resolveActivity(phoneIntent, PackageManager.MATCH_DEFAULT_ONLY);
            if (resolveInfo != null) {
                String packageName = resolveInfo.activityInfo.packageName;
                if (BuildConfig.DEBUG) Log.i(TAG, "Dialer resolves to:" + packageName + "/" + resolveInfo.activityInfo.name);

                if ((resolveInfo.activityInfo.name != null) && (!resolveInfo.activityInfo.name.equals(DEFAULT_RESOLVER))) {
                    String activityName = resolveInfo.activityInfo.name;
                    if(packageName.equals("com.google.android.dialer")) {
                        // Default dialer has two different activities, one when calling a phone number and one when opening the app from the launcher.
                        // (com.google.android.apps.dialer.extensions.GoogleDialtactsActivity vs. com.google.android.dialer.extensions.GoogleDialtactsActivity)
                        // (notice the .apps. in the middle)
                        // The phoneIntent above resolve to the former, which isn't exposed as a Launcher activity and thus can't be displayed as a favorite
                        // This hack uses the correct resolver when the application id is the default dialer.
                        // In terms of maintenance, if Android was to change the name of the phone's main resolver, the favorite would simply not appear
                        // and we would have to update the String below to the new default resolver
                        activityName = "com.google.android.dialer.extensions.GoogleDialtactsActivity";
                    }
                    defaultApps.add("app://" + packageName + "/" + activityName);
                } else {
                    ResolveInfo resolveInfoSystem = mainActivity.getPackageManager().resolveActivity(phoneIntent, PackageManager.MATCH_SYSTEM_ONLY);
                    if (resolveInfoSystem != null) {
                        String packageNameSystem = resolveInfoSystem.activityInfo.packageName;
                        if (BuildConfig.DEBUG) Log.i(TAG, "Dialer (system) resolves to:" + packageNameSystem + "/" + resolveInfoSystem.activityInfo.name);
                        if ((resolveInfoSystem.activityInfo.name != null) && (!resolveInfoSystem.activityInfo.name.equals(DEFAULT_RESOLVER))) {
                            String activityName = resolveInfoSystem.activityInfo.name;
                            if (packageNameSystem.equals("com.google.android.dialer")) {
                                // Default dialer has two different activities, one when calling a phone number and one when opening the app from the launcher.
                                // (com.google.android.apps.dialer.extensions.GoogleDialtactsActivity vs. com.google.android.dialer.extensions.GoogleDialtactsActivity)
                                // (notice the .apps. in the middle)
                                // The phoneIntent above resolve to the former, which isn't exposed as a Launcher activity and thus can't be displayed as a favorite
                                // This hack uses the correct resolver when the application id is the default dialer.
                                // In terms of maintenance, if Android was to change the name of the phone's main resolver, the favorite would simply not appear
                                // and we would have to update the String below to the new default resolver
                                activityName = "com.google.android.dialer.extensions.GoogleDialtactsActivity";
                            }
                            defaultApps.add("app://" + packageNameSystem + "/" + activityName);
                        }
                    }
                }
            }
        }
        {
            //Default contacts app
            Intent contactsIntent = new Intent(Intent.ACTION_DEFAULT, ContactsContract.Contacts.CONTENT_URI);
            ResolveInfo resolveInfo = mainActivity.getPackageManager().resolveActivity(contactsIntent, PackageManager.MATCH_DEFAULT_ONLY);
            if (resolveInfo != null) {
                String packageName = resolveInfo.activityInfo.packageName;
                if (BuildConfig.DEBUG) Log.i(TAG, "Contacts resolves to:" + packageName);
                if (resolveInfo.activityInfo.name != null && !resolveInfo.activityInfo.name.equals(DEFAULT_RESOLVER)) {
                    defaultApps.add("app://" + packageName + "/" + resolveInfo.activityInfo.name);
                }
            }

        }
        {
            //Default browser
            Intent browserIntent = new Intent("android.intent.action.VIEW", Uri.parse("http://"));
            ResolveInfo resolveInfo = mainActivity.getPackageManager().resolveActivity(browserIntent, PackageManager.MATCH_DEFAULT_ONLY);
            if (resolveInfo != null) {
                String packageName = resolveInfo.activityInfo.packageName;
                if (BuildConfig.DEBUG) Log.i(TAG, "Browser resolves to:" + packageName);

                if ((resolveInfo.activityInfo.name != null) && (!resolveInfo.activityInfo.name.equals(DEFAULT_RESOLVER))) {
                    String activityName = resolveInfo.activityInfo.name;
                    if(packageName.equalsIgnoreCase("com.android.chrome")) {
                        // Chrome has two different activities, one for Launcher and one when opening an URL.
                        // The browserIntent above resolve to the latter, which isn't exposed as a Launcher activity and thus can't be displayed
                        // This hack uses the correct resolver when the application is Chrome.
                        // In terms of maintenance, if Chrome was to change the name of the main resolver, the favorite would simply not appear
                        // and we would have to update the String below to the new default resolver
                        activityName = "com.google.android.apps.chrome.Main";
                    }
                    defaultApps.add("app://" + packageName + "/" + activityName);
                }
            }
        }
        {
            //Default camera
            Intent camera = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            ResolveInfo resolveInfo = mainActivity.getPackageManager().resolveActivity(camera, PackageManager.MATCH_DEFAULT_ONLY);
            if (resolveInfo != null) {
                String packageName = resolveInfo.activityInfo.packageName;
                Log.i(TAG, "Camera resolves to:" + packageName + "/"+resolveInfo.activityInfo.name);
                if ((resolveInfo.activityInfo.name != null) && (!resolveInfo.activityInfo.name.equals(DEFAULT_RESOLVER))) {
                    Intent launchIntent = mainActivity.getPackageManager().getLaunchIntentForPackage(resolveInfo.activityInfo.packageName);
                    if (launchIntent != null && launchIntent.getComponent()!=null) {
                        String activityName = launchIntent.getComponent().getClassName();
                        if (BuildConfig.DEBUG) {
                            Log.i(TAG, "Adding camera:" + packageName + "/" + activityName);
                        }
                        defaultApps.add ("app://" + packageName + "/" + activityName);
                    }
                }
            }
        }
        return defaultApps.toArray(new String[0]);
    }



    @Override
    public void onClick(View view) {
        Result.fromPojo(mainActivity, (Pojo) view.getTag()).fastLaunch(mainActivity, view);
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    @Override
    public boolean onLongClick(View view) {
        Pojo pojo = (Pojo) view.getTag();
        Result result = Result.fromPojo(mainActivity, pojo);
        boolean onHome = dataHandler().getHomeFavoritePosition(pojo.getFavoriteId()) != null;
        ListPopup popup = result.getPopupMenu(mainActivity, mainActivity.adapter, view,
                onHome ? () -> showFavoriteSizes(pojo.getFavoriteId()) : null);
        mainActivity.registerPopup(popup);
        popup.show(view);
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        return true;
    }

    private int homeSizePx(String id) {
        return Math.round(dataHandler().getHomeFavoriteSizeDp(id) * mainActivity.getResources().getDisplayMetrics().density);
    }

    private void showFavoriteSizes(String id) {
        int currentSize = dataHandler().getHomeFavoriteSizeDp(id);
        int selected = -1;
        for (int i = 0; i < HOME_SIZES_DP.length; i++) {
            if (HOME_SIZES_DP[i] == currentSize) selected = i;
        }
        new AlertDialog.Builder(mainActivity)
                .setTitle(R.string.resize_favorite)
                .setSingleChoiceItems(R.array.home_favorite_size_labels, selected, (dialog, index) -> {
                    dataHandler().setHomeFavoriteSizeDp(id, HOME_SIZES_DP[index]);
                    onFavoriteChange();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private boolean isExternalFavoriteBarEnabled() {
        return prefs.getBoolean("enable-favorites-bar", true);
    }

    @Override
    public boolean onTouch(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getRawX();
                downY = event.getRawY();
                return true;
            case MotionEvent.ACTION_MOVE:
                int slop = ViewConfiguration.get(mainActivity).getScaledTouchSlop();
                if (draggedImage == null && Math.hypot(event.getRawX() - downX, event.getRawY() - downY) > slop) {
                    draggedImage = view;
                    updateHomeVisibility();
                    // A non-global drag carries only the local view identity.
                    if (view.startDragAndDrop(ClipData.newPlainText("", ""), new View.DragShadowBuilder(view), view, 0)) {
                        view.setAlpha(0.35f);
                    } else {
                        draggedImage = null;
                        updateHomeVisibility();
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (draggedImage == null) {
                    if (event.getEventTime() - event.getDownTime() >= ViewConfiguration.getLongPressTimeout())
                        view.performLongClick();
                    else
                        view.performClick();
                }
                return true;
            default:
                return true;
        }
    }

    private static float fraction(float center, int size, int available) {
        return Math.max(0, Math.min(1, (center - size / 2f) / Math.max(1, available - size)));
    }

    @Override
    public boolean onDrag(View target, DragEvent event) {
        if (draggedImage == null || event.getLocalState() != draggedImage) return false;
        switch (event.getAction()) {
            case DragEvent.ACTION_DROP:
                String id = ((Pojo) draggedImage.getTag()).getFavoriteId();
                if (target == home) {
                    int size = homeSizePx(id);
                    float x = fraction(event.getX() - home.getPaddingLeft(), size,
                            home.getWidth() - home.getPaddingLeft() - home.getPaddingRight());
                    float y = fraction(event.getY() - home.getPaddingTop(), size, home.getHeight() - home.getPaddingTop());
                    dataHandler().placeFavoriteOnHome(id, x, y);
                } else {
                    ViewGroup bar = mainActivity.favoritesBar;
                    String beforeId = null;
                    boolean rtl = bar.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                    for (int i = 0; i < bar.getChildCount(); i++) {
                        View slot = bar.getChildAt(i);
                        View icon = slot.findViewById(R.id.favorite_item_image);
                        float center = (slot.getLeft() + slot.getRight()) / 2f;
                        if (icon != draggedImage && (rtl ? event.getX() >= center : event.getX() <= center)) {
                            beforeId = ((Pojo) icon.getTag()).getFavoriteId();
                            break;
                        }
                    }
                    dataHandler().placeFavoriteOnBar(id, beforeId);
                }
                return true;
            case DragEvent.ACTION_DRAG_ENDED:
                draggedImage.setAlpha(1f);
                draggedImage = null;
                updateHomeVisibility();
                onFavoriteChange();
                break;
            default:
                break;
        }
        return true;
    }
}
