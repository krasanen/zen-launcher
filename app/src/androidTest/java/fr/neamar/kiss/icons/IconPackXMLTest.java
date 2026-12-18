package fr.neamar.kiss.icons;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class IconPackXMLTest {
    @Test
    public void readinessCheckReturnsWhileLoaderOwnsPackMonitor() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        IconPackXML pack = new IconPackXML(context.getPackageName());
        FutureTask<Boolean> check = new FutureTask<>(pack::isLoaded);

        synchronized (pack) {
            // Hold the same monitor as load() so the outcome is independent of pack size.
            new Handler(Looper.getMainLooper()).post(check);
            assertFalse(check.get(2, TimeUnit.SECONDS));
        }

        pack.load(context.getPackageManager());
        assertTrue(pack.isLoaded());
    }
}
