package app.qrierr.launcher;

import java.text.DateFormatSymbols;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;

/** Stable filename convention for QRierrM settings backups. */
final class SettingsBackupNaming {
    static final String EXTENSION = ".qrierrm.settings";

    private SettingsBackupNaming() {}

    static String fileName(Calendar date) {
        if (date == null) throw new IllegalArgumentException("date is required");
        return fileName(date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH));
    }

    static String fileName(int year, int zeroBasedMonth, int day) {
        if (year < 1 || zeroBasedMonth < Calendar.JANUARY || zeroBasedMonth > Calendar.DECEMBER) {
            throw new IllegalArgumentException("Invalid backup date");
        }
        GregorianCalendar validated = new GregorianCalendar(Locale.ROOT);
        validated.setLenient(false);
        validated.clear();
        validated.set(year, zeroBasedMonth, day);
        try {
            validated.getTime();
        } catch (IllegalArgumentException invalidDate) {
            throw new IllegalArgumentException("Invalid backup date", invalidDate);
        }
        String month = new DateFormatSymbols(Locale.ENGLISH).getMonths()[zeroBasedMonth];
        return String.format(Locale.ROOT, "QRierrM-Settings %04d-%s-%02d%s",
            year, month, day, EXTENSION);
    }
}
