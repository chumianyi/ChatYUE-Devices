/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Derived from twoyi (https://github.com/twoyi/twoyi), Copyright (c) weishu.
 * 本产品将品牌文案 "两仪" 显示为 "虚拟化"，代码来源与协议依本声明保留。
 */
package io.twoyi.utils;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.AssetManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;

import com.hzy.libp7zip.P7ZipApi;
import com.topjohnwu.superuser.Shell;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Properties;
import java.util.TimeZone;

/** ROM（rootfs.7z）管理：校验、解压、路径约定。剥离了原工程的埋点与 UI。 */
public final class RomManager {
    private static final String TAG = "RomManager";
    private static final String ROOTFS_NAME = "rootfs.7z";
    private static final String ROM_INFO_FILE = "rom.ini";
    private static final String DEFAULT_INFO = "unknown";
    private static final String LOADER_FILE = "libloader.so";

    private RomManager() {
    }

    public static void initRootfs(Context context) {
        File propFile = getVendorPropFile(context);
        Properties properties = new Properties();
        properties.setProperty("persist.sys.language", Locale.getDefault().getLanguage());
        properties.setProperty("persist.sys.country", Locale.getDefault().getCountry());
        properties.setProperty("persist.sys.timezone", TimeZone.getDefault().getID());
        properties.setProperty("ro.sf.lcd_density", String.valueOf(DisplayMetrics.DENSITY_DEVICE_STABLE));
        try (Writer writer = new FileWriter(propFile)) {
            properties.store(writer, null);
        } catch (IOException ignored) {
        }
    }

    public static void ensureBootFiles(Context context) {
        File devDir = new File(getRootfsDir(context), "dev");
        ensureDir(new File(devDir, "input"));
        ensureDir(new File(devDir, "socket"));
        ensureDir(new File(devDir, "maps"));
        ensureDir(new File(context.getDataDir(), "socket"));
        createLoaderSymlink(context);
        killOrphanProcess();
        saveLastKmsg(context);
    }

    private static void createLoaderSymlink(Context context) {
        Path loaderSymlink = new File(context.getDataDir(), "loader64").toPath();
        String loaderPath = getLoaderPath(context);
        try {
            Files.deleteIfExists(loaderSymlink);
            Files.createSymbolicLink(loaderSymlink, Paths.get(loaderPath));
        } catch (IOException e) {
            Log.e(TAG, "symlink loader failed", e);
        }
    }

    private static void killOrphanProcess() {
        try {
            Shell shell = ShellUtil.newSh();
            shell.newJob().add("ps -ef | awk '{if($3==1) print $2}' | xargs kill -9").exec();
        } catch (Throwable ignored) {
        }
    }

    private static void saveLastKmsg(Context context) {
        try {
            File lastKmsgFile = new File(context.getDataDir(), "last_kmsg");
            File kmsgFile = new File(context.getDataDir(), "kmsg");
            Files.move(kmsgFile.toPath(), lastKmsgFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Throwable ignored) {
        }
    }

    public static class RomInfo {
        public String author = DEFAULT_INFO;
        public String version = DEFAULT_INFO;
        public String desc = DEFAULT_INFO;
        public String md5 = "";
        public long code = 0;

        public boolean isValid() {
            return code > 0;
        }
    }

    public static final RomInfo DEFAULT_ROM_INFO = new RomInfo();

    public static boolean romExist(Context context) {
        return new File(getRootfsDir(context), "init").exists();
    }

    public static boolean needsUpgrade(Context context) {
        RomInfo current = getCurrentRomInfo(context);
        if (!current.isValid()) return true;
        RomInfo asset = getRomInfoFromAssets(context);
        return asset.code > current.code;
    }

    public static RomInfo getCurrentRomInfo(Context context) {
        File infoFile = new File(getRootfsDir(context), ROM_INFO_FILE);
        try (FileInputStream in = new FileInputStream(infoFile)) {
            return getRomInfo(in);
        } catch (Throwable e) {
            return DEFAULT_ROM_INFO;
        }
    }

    public static String getLoaderPath(Context context) {
        ApplicationInfo info = context.getApplicationInfo();
        return new File(info.nativeLibraryDir, LOADER_FILE).getAbsolutePath();
    }

    public static RomInfo getRomInfoFromAssets(Context context) {
        AssetManager assets = context.getAssets();
        try (InputStream in = assets.open(ROM_INFO_FILE)) {
            return getRomInfo(in);
        } catch (Throwable ignored) {
        }
        return DEFAULT_ROM_INFO;
    }

    private static RomInfo getRomInfo(InputStream in) {
        Properties prop = new Properties();
        try {
            prop.load(in);
            RomInfo info = new RomInfo();
            info.author = prop.getProperty("author");
            info.code = Long.parseLong(prop.getProperty("code"));
            info.version = prop.getProperty("version");
            info.desc = prop.getProperty("desc", DEFAULT_INFO);
            info.md5 = prop.getProperty("md5");
            return info;
        } catch (Throwable e) {
            Log.e(TAG, "read rom info err", e);
            return DEFAULT_ROM_INFO;
        }
    }

    public static boolean extractRootfsInAssets(Context context) {
        long t1 = SystemClock.elapsedRealtime();
        File rootfs7z = context.getFileStreamPath(ROOTFS_NAME);
        try (InputStream in = new BufferedInputStream(context.getAssets().open(ROOTFS_NAME));
             OutputStream os = new BufferedOutputStream(new FileOutputStream(rootfs7z))) {
            byte[] buffer = new byte[10240];
            int count;
            while ((count = in.read(buffer)) > 0) {
                os.write(buffer, 0, count);
            }
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
        long t2 = SystemClock.elapsedRealtime();
        int ret = extractRootfs(context, rootfs7z);
        long t3 = SystemClock.elapsedRealtime();
        Log.i(TAG, "extract rootfs, read assets: " + (t2 - t1) + " un7z: " + (t3 - t2) + " ret: " + ret);
        return ret == 0;
    }

    public static int extractRootfs(Context context, File rootfs7z) {
        int cpu = Runtime.getRuntime().availableProcessors();
        return P7ZipApi.executeCommand(String.format(Locale.US, "7z x -mmt=%d -aoa '%s' '-o%s'",
                cpu, rootfs7z, context.getDataDir()));
    }

    public static void extractRootfs(Context context, boolean romExist, boolean needsUpgrade, boolean forceInstall) {
        removePartition(context, "system");
        removePartition(context, "vendor");
        if (!romExist || forceInstall || needsUpgrade) {
            extractRootfsInAssets(context);
        }
    }

    public static void reboot(Context context) {
        File initFile = new File(getRootfsDir(context), "init");
        Log.i(TAG, "reboot requested, rom exists: " + initFile.exists());
    }

    public static File getRootfsDir(Context context) {
        return new File(context.getDataDir(), "rootfs");
    }

    public static File getVendorDir(Context context) {
        return new File(getRootfsDir(context), "vendor");
    }

    public static File getVendorPropFile(Context context) {
        return new File(getVendorDir(context), "default.prop");
    }

    public static File getRomSdcardDir(Context context) {
        return new File(getRootfsDir(context), "sdcard");
    }

    private static void removePartition(Context context, String partition) {
        IOUtils.deleteDirectory(new File(getRootfsDir(context), partition));
    }

    private static void ensureDir(File file) {
        if (!file.exists()) file.mkdirs();
    }

    public static boolean isAndroid12() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
    }
}
