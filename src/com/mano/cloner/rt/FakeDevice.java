package com.mano.cloner.rt;

import android.content.ContentResolver;
import android.net.wifi.WifiInfo;
import android.os.Build;
import android.provider.Settings;

import java.util.Locale;

/**
 * Injected into a clone's APK. The clone's own calls to Build.*, Settings.Secure, Locale and the
 * wifi/telephony getters are redirected here, so the app reads the values مُستنسِخ generated for that
 * space instead of the phone's real ones.
 *
 * The placeholders below are replaced with the real generated values when مُستنسِخ builds the clone.
 * A value that ends up empty means "no simulation for this one": the real value is returned instead,
 * so a clone can never crash because of a missing value.
 */
public final class FakeDevice {

    public static String SERIAL = "@@id_serial@@";
    public static String MODEL = "@@id_model@@";
    public static String BRAND = "@@id_brand@@";
    public static String MANUFACTURER = "@@id_manufacturer@@";
    public static String DEVICE = "@@id_device@@";
    public static String PRODUCT = "@@id_product@@";
    public static String HARDWARE = "@@id_hardware@@";
    public static String BOARD = "@@id_board@@";
    public static String ANDROID_ID = "@@id_android_id@@";
    public static String MAC = "@@id_mac@@";
    public static String COUNTRY = "@@id_country@@";

    private FakeDevice() { }

    private static boolean has(String v) { return v != null && v.length() > 0; }

    public static String getSerial() {
        if (has(SERIAL)) return SERIAL;
        try {
            return Build.getSerial();
        } catch (Throwable t) {
            return Build.UNKNOWN;
        }
    }

    public static String getString(ContentResolver cr, String key) {
        if (key != null) {
            if (key.equals("android_id") && has(ANDROID_ID)) return ANDROID_ID;
            if ((key.equals("bluetooth_address") || key.equals("wifi_mac")) && has(MAC)) return MAC;
        }
        try {
            return Settings.Secure.getString(cr, key);
        } catch (Throwable t) {
            return null;
        }
    }

    public static Locale getDefault() {
        Locale base = Locale.getDefault();
        if (!has(COUNTRY)) return base;
        return new Locale(base.getLanguage(), COUNTRY);
    }

    public static String getMacAddress(WifiInfo info) {
        if (has(MAC)) return MAC;
        try {
            return info == null ? null : info.getMacAddress();
        } catch (Throwable t) {
            return null;
        }
    }

    public static String getNetworkCountryIso(android.telephony.TelephonyManager tm) {
        if (has(COUNTRY)) return COUNTRY.toLowerCase(Locale.US);
        try {
            return tm == null ? null : tm.getNetworkCountryIso();
        } catch (Throwable t) {
            return null;
        }
    }

    public static String getSimCountryIso(android.telephony.TelephonyManager tm) {
        if (has(COUNTRY)) return COUNTRY.toLowerCase(Locale.US);
        try {
            return tm == null ? null : tm.getSimCountryIso();
        } catch (Throwable t) {
            return null;
        }
    }

    public static byte[] getHardwareAddress(java.net.NetworkInterface ni) {
        if (has(MAC)) {
            String[] parts = MAC.split(":");
            byte[] out = new byte[parts.length];
            try {
                for (int i = 0; i < parts.length; i++) out[i] = (byte) Integer.parseInt(parts[i], 16);
                return out;
            } catch (Throwable ignored) {
            }
        }
        try {
            return ni == null ? null : ni.getHardwareAddress();
        } catch (Throwable t) {
            return null;
        }
    }
}
