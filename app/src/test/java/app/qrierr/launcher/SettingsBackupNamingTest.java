package app.qrierr.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Test;
import java.util.Calendar;

public class SettingsBackupNamingTest {
    @Test public void formatsYearMonthNameAndDayWithRequiredExtension() {
        assertEquals("QRierrM-Settings 2026-December-23.qrierrm.settings",
            SettingsBackupNaming.fileName(2026, Calendar.DECEMBER, 23));
    }

    @Test public void acceptsCalendarDate() {
        Calendar date = Calendar.getInstance();
        date.clear();
        date.set(2026, Calendar.JANUARY, 4);
        assertEquals("QRierrM-Settings 2026-January-04.qrierrm.settings",
            SettingsBackupNaming.fileName(date));
    }

    @Test public void acceptsLeapDayOnlyInLeapYears() {
        assertEquals("QRierrM-Settings 2024-February-29.qrierrm.settings",
            SettingsBackupNaming.fileName(2024, Calendar.FEBRUARY, 29));
        assertInvalid(2025, Calendar.FEBRUARY, 29);
    }

    @Test public void rejectsImpossibleMonthDays() {
        assertInvalid(2026, Calendar.FEBRUARY, 31);
        assertInvalid(2026, Calendar.APRIL, 31);
        assertInvalid(2026, Calendar.JANUARY, 0);
    }

    private static void assertInvalid(int year, int month, int day) {
        try {
            SettingsBackupNaming.fileName(year, month, day);
            fail("Expected invalid date to be rejected");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }
}
