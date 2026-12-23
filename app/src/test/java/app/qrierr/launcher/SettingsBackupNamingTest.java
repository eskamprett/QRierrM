package app.qrierr.launcher;
import static org.junit.Assert.assertEquals;
import org.junit.Test;
import java.util.Calendar;
public class SettingsBackupNamingTest {
 @Test public void formatsYearMonthNameAndDayWithRequiredExtension() {
  assertEquals("QRierrM-Settings 2026-December-23.qrierrm.backup", SettingsBackupNaming.fileName(2026, Calendar.DECEMBER, 23));
 }
 @Test public void acceptsCalendarDate() {
  Calendar date=Calendar.getInstance(); date.clear(); date.set(2026,Calendar.JANUARY,4);
  assertEquals("QRierrM-Settings 2026-January-04.qrierrm.backup",SettingsBackupNaming.fileName(date));
 }
}
