#!/usr/bin/env python3
"""Generate one AndroidManifest.xml per device variant.

The Java package stays com.chatyue.app so generated R.java is shared, while
the manifest package (applicationId) differs per device so all four APKs can
be installed side by side on a test device.
"""
import argparse
from pathlib import Path

PERMISSIONS = """    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
    <uses-permission android:name="android.permission.CAMERA" />
    <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" />
    <uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" />
    <uses-permission android:name="android.permission.MANAGE_EXTERNAL_STORAGE" />
"""

COMMON_APP_OPEN = """    <application
        android:name="com.chatyue.app.ChatYueApp"
        android:allowBackup="true"
        android:icon="@drawable/ic_launcher"
        android:label="{label}"
        android:theme="{theme}"
        android:usesCleartextTraffic="true"{banner}>"""

COMMON_PROVIDER = """        <provider
            android:name="com.chatyue.app.content.AgentFileProvider"
            android:authorities="{pkg}.files"
            android:exported="false"
            android:grantUriPermissions="true" />

        <activity
            android:name="com.chatyue.app.ErrorActivity"
            android:exported="false"
            android:process=":error"
            android:label="{label}"
            android:taskAffinity="{pkg}.error"
            android:excludeFromRecents="true" />"""

COMMON_END = """    </application>
</manifest>
"""

def launcher(activity, label, orientation=None):
    orient = f'\n            android:screenOrientation="{orientation}"' if orientation else ''
    return f"""        <activity
            android:name="{activity}"
            android:configChanges="keyboardHidden|orientation|screenSize"
            android:exported="true"
            android:label="{label}"
            android:launchMode="singleTop"
            android:windowSoftInputMode="adjustResize"{orient}>
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
"""

def manifest(variant):
    pkg = {
        'phone': 'com.chatyue.app',
        'tablet': 'com.chatyue.app.tablet',
        'tv': 'com.chatyue.app.tv',
        'wear': 'com.chatyue.app.wear',
    }[variant]
    title = {
        'phone': 'ChatYUE',
        'tablet': 'ChatYUE Tablet',
        'tv': 'ChatYUE TV',
        'wear': 'ChatYUE Watch',
    }[variant]
    theme = '@style/DeviceTheme' if variant in ('tv', 'wear') else '@style/AppTheme'
    min_sdk = {'phone': 3, 'tablet': 14, 'tv': 21, 'wear': 20}[variant]
    meta = f'\n        <meta-data android:name="com.chatyue.device" android:value="{variant}" />'
    features = ''
    if variant == 'tv':
        features = """    <uses-feature android:name="android.software.leanback" android:required="true" />
    <uses-feature android:name="android.hardware.touchscreen" android:required="false" />
"""
    elif variant == 'wear':
        features = """    <uses-feature android:name="android.hardware.type.watch" android:required="true" />
"""
    screens = ''
    if variant == 'tablet':
        screens = """    <supports-screens
        android:largeScreens="true"
        android:xlargeScreens="true"
        android:normalScreens="true"
        android:smallScreens="false"
        android:anyDensity="true" />
"""
    banner = '\n        android:banner="@drawable/tv_banner"' if variant == 'tv' else ''
    app_open = COMMON_APP_OPEN.format(label=title, theme=theme, banner=banner)

    if variant == 'tablet':
        activity = launcher('com.chatyue.app.MainActivity', title)
    elif variant == 'tv':
        activity = f"""        <activity
            android:name="com.chatyue.app.TvActivity"
            android:configChanges="keyboardHidden|orientation|screenSize"
            android:exported="true"
            android:label="{title}"
            android:banner="@drawable/tv_banner"
            android:screenOrientation="landscape"
            android:launchMode="singleTop"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
            </intent-filter>
        </activity>
"""
    elif variant == 'wear':
        activity = launcher('com.chatyue.app.WearActivity', title, 'portrait')
    else:
        activity = launcher('com.chatyue.app.MainActivity', title)

    body = f'''<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="{pkg}">

    <uses-sdk android:minSdkVersion="{min_sdk}" android:targetSdkVersion="30" />

{PERMISSIONS}{features}{screens}
{app_open}{meta}

{activity}
        <!-- 经典模式与错误页仍然保留，方便低版本设备与崩溃回退。 -->
        <activity
            android:name="com.chatyue.app.LegacyActivity"
            android:configChanges="keyboardHidden|orientation"
            android:exported="false"
            android:label="{title}"
            android:windowSoftInputMode="adjustResize" />

{COMMON_PROVIDER.format(pkg=pkg, label=title)}
{COMMON_END}'''
    return body

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('variant', choices=['phone', 'tablet', 'tv', 'wear'])
    ap.add_argument('output')
    args = ap.parse_args()
    Path(args.output).write_text(manifest(args.variant), encoding='utf-8')

if __name__ == '__main__':
    main()
