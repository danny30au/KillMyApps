package dedeadend.killmyapps.model;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AppInfo implements Comparable<AppInfo> {
    private final String name;
    private final String pkgName;
    private final String sortKey;
    private final Drawable icon;

    public AppInfo(String name, String pkgName, Drawable icon) {
        this.pkgName = pkgName != null ? pkgName : "";
        this.name = name != null ? name : this.pkgName;
        this.sortKey = this.name.toLowerCase(Locale.ROOT);
        this.icon = icon;
    }

    AppInfo(PackageManager pm, ApplicationInfo applicationInfo) {
        CharSequence label = applicationInfo.loadLabel(pm);
        this.pkgName = applicationInfo.packageName != null ? applicationInfo.packageName : "";
        this.name = label != null ? label.toString() : this.pkgName;
        this.sortKey = this.name.toLowerCase(Locale.ROOT);
        this.icon = applicationInfo.loadIcon(pm);
    }

    AppInfo(PackageManager pm, ResolveInfo resolveInfo) {
        CharSequence label = resolveInfo.loadLabel(pm);
        this.pkgName = (resolveInfo.activityInfo != null && resolveInfo.activityInfo.packageName != null)
                ? resolveInfo.activityInfo.packageName : "";
        this.name = label != null ? label.toString() : this.pkgName;
        this.sortKey = this.name.toLowerCase(Locale.ROOT);
        this.icon = resolveInfo.loadIcon(pm);
    }

    public String getName() {
        return name;
    }

    public String getPkgName() {
        return pkgName;
    }

    /** Precomputed lowercase name for allocation-free sorting and filtering. */
    public String getSortKey() {
        return sortKey;
    }

    public Drawable getIcon() {
        return icon;
    }

    @Override
    public int compareTo(@NonNull AppInfo b) {
        int cmp = this.sortKey.compareTo(b.sortKey);
        if (cmp != 0) return cmp;
        return this.pkgName.compareTo(b.pkgName);
    }

    public static class utils {
        public static List<AppInfo> applicationInfoList2AppInfoList(Context context, List<ApplicationInfo> applicationsInfo) {
            PackageManager pm = context.getPackageManager();
            List<AppInfo> appsList = new ArrayList<>(applicationsInfo.size());
            for (ApplicationInfo applicationInfo : applicationsInfo) {
                appsList.add(new AppInfo(pm, applicationInfo));
            }
            return appsList;
        }

        public static List<AppInfo> resolveInfoList2AppInfoList(Context context, List<ResolveInfo> resolvesInfo) {
            PackageManager pm = context.getPackageManager();
            List<AppInfo> appsList = new ArrayList<>(resolvesInfo.size());
            for (ResolveInfo resolveInfo : resolvesInfo) {
                appsList.add(new AppInfo(pm, resolveInfo));
            }
            return appsList;
        }
    }
}
