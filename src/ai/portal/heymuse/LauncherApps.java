package ai.portal.heymuse;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class LauncherApps {
    private static final String[][] PORTAL_APPS = {
        {"Contacts", "com.facebook.alohaapps.contacts", "com.facebook.aloha.app.contacts.activities.landing.AlohaContactsMainActivity"},
        {"App Store", "com.facebook.alohaservices.abilitymanager", "com.facebook.aloha.app.abilitycenter.AbilityCenterActivity"},
        {"Settings", "com.facebook.alohaapps.settings", "com.facebook.aloha.system.settings.SettingsActivity"},
        {"Launcher settings", "ai.portal.heymuse", "ai.portal.heymuse.MainActivity"},
        {"Help", "com.facebook.alohaapps.settings", "com.facebook.aloha.system.settings.help.HelpActivity"},
        {"Muse", "com.facebook.aura", "com.facebook.aura.main.AuraMainActivity"},
        {"Immortal", "com.immortal.launcher", "com.immortal.launcher.ImmortalAppEntry"},
        {"Tailscale", "com.tailscale.ipn", "com.tailscale.ipn.MainActivity"},
        {"Home Assistant", "io.homeassistant.companion.android.minimal", "io.homeassistant.companion.android.launch.LaunchActivity"},
        {"Shizuku", "moe.shizuku.privileged.api", "moe.shizuku.manager.MainActivity"},
        {"Browser", "org.chromium.chrome", "com.google.android.apps.chrome.Main"}
    };

    private final Context context;
    private final PackageManager packages;
    private final SharedPreferences settings;
    private final Map<ComponentName, String> installed = new LinkedHashMap<>();

    LauncherApps(Context context) {
        this.context = context;
        packages = context.getPackageManager();
        settings = context.getSharedPreferences("muse_helper", Context.MODE_PRIVATE);
    }

    void refreshInstalled() {
        installed.clear();
        for (String[] entry : PORTAL_APPS) {
            ComponentName component = new ComponentName(entry[1], entry[2]);
            try {
                ActivityInfo info = packages.getActivityInfo(component, 0);
                if (info.exported && info.enabled) installed.put(component, entry[0]);
            } catch (PackageManager.NameNotFoundException ignored) {
                // Bundled apps vary across Portal firmware versions.
            }
        }
        Set<String> included = new HashSet<>();
        for (ComponentName component : installed.keySet()) included.add(component.getPackageName());

        Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> results = new ArrayList<>(packages.queryIntentActivities(launch, 0));
        results.sort(Comparator.comparing(item -> item.loadLabel(packages).toString().toLowerCase(Locale.ROOT)));
        for (ResolveInfo entry : results) {
            ActivityInfo activity = entry.activityInfo;
            String name = activity.packageName;
            if (name.equals(context.getPackageName()) || !activity.exported
                    || (activity.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    || !included.add(name)) continue;
            installed.put(new ComponentName(name, activity.name), entry.loadLabel(packages).toString());
        }
    }

    private List<ComponentName> ordered() {
        Set<ComponentName> order = new LinkedHashSet<>();
        String saved = settings.getString("launcher_app_order", "");
        for (String name : saved.split("\n")) {
            ComponentName component = ComponentName.unflattenFromString(name);
            if (installed.containsKey(component)) order.add(component);
        }
        order.addAll(installed.keySet());
        return new ArrayList<>(order);
    }

    Map<ComponentName, String> filtered(boolean hidden) {
        Set<String> hiddenNames = settings.getStringSet("launcher_hidden_apps", new HashSet<>());
        Map<ComponentName, String> result = new LinkedHashMap<>();
        for (ComponentName app : ordered()) {
            if (hiddenNames.contains(app.flattenToString()) == hidden) result.put(app, installed.get(app));
        }
        return result;
    }

    void setHidden(ComponentName app, boolean hide) {
        Set<String> hidden = new HashSet<>(settings.getStringSet("launcher_hidden_apps", new HashSet<>()));
        if (hide) hidden.add(app.flattenToString());
        else hidden.remove(app.flattenToString());
        settings.edit().putStringSet("launcher_hidden_apps", hidden).apply();
    }

    void move(ComponentName from, ComponentName to) {
        List<ComponentName> order = ordered();
        int target = order.indexOf(to);
        if (from.equals(to) || target < 0 || !order.remove(from)) return;
        order.add(target, from);
        List<String> names = new ArrayList<>();
        for (ComponentName app : order) names.add(app.flattenToString());
        settings.edit().putString("launcher_app_order", String.join("\n", names)).apply();
    }

    boolean canUninstall(ComponentName component) {
        if (component.getPackageName().equals(context.getPackageName())) return false;
        try {
            int flags = packages.getApplicationInfo(component.getPackageName(), 0).flags;
            return (flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0;
        } catch (PackageManager.NameNotFoundException ignored) {
            return false;
        }
    }

    Drawable icon(ComponentName component) {
        if (component.getPackageName().equals(context.getPackageName())) {
            int icon = context.getResources().getIdentifier("launcher_settings_tile", "drawable",
                    context.getPackageName());
            if (icon != 0) return context.getDrawable(icon);
        }
        try {
            ActivityInfo info = packages.getActivityInfo(component, 0);
            int id = info.getIconResource();
            if (id != 0) {
                Drawable icon = packages.getResourcesForApplication(info.applicationInfo)
                        .getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null);
                if (icon instanceof BitmapDrawable) {
                    BitmapDrawable bitmap = (BitmapDrawable) icon.mutate();
                    if (bitmap.getBitmap().getDensity() > 0) bitmap.setTargetDensity(bitmap.getBitmap().getDensity());
                    bitmap.setFilterBitmap(true);
                    return bitmap;
                }
                if (icon != null) return icon;
            }
            return packages.getActivityIcon(component);
        } catch (PackageManager.NameNotFoundException | Resources.NotFoundException ignored) {
            return packages.getDefaultActivityIcon();
        }
    }
}
