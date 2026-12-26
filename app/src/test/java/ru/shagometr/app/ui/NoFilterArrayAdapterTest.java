package ru.shagometr.app.ui;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import ru.shagometr.app.R;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NoFilterArrayAdapterTest {
    @Test
    public void filteringByCurrentValueKeepsAllSevenOptionsInOrder() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        List<String> items = Arrays.asList(
                "1 минута", "5 минут", "10 минут", "15 минут", "20 минут", "25 минут", "30 минут");
        NoFilterArrayAdapter adapter = new NoFilterArrayAdapter(context, R.layout.item_dropdown, items);

        final CountDownLatch finished = new CountDownLatch(1);
        // Именно это делает AutoCompleteTextView при открытии списка: фильтрует по текущему тексту.
        adapter.getFilter().filter("5 минут", count -> finished.countDown());
        long deadline = System.currentTimeMillis() + 3000L;
        while (finished.getCount() > 0 && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }

        assertEquals(0L, finished.getCount());
        assertEquals(7, adapter.getCount());
        assertEquals("1 минута", adapter.getItem(0));
        assertEquals("5 минут", adapter.getItem(1));
        assertEquals("10 минут", adapter.getItem(2));
        assertEquals("30 минут", adapter.getItem(6));
    }

    @Test
    public void filterReturnsEveryOriginalItem() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        List<String> items = Arrays.asList("1 минута", "5 минут", "10 минут");
        NoFilterArrayAdapter adapter = new NoFilterArrayAdapter(context, R.layout.item_dropdown, items);
        final Object[] received = new Object[1];
        final CountDownLatch finished = new CountDownLatch(1);
        adapter.getFilter().filter("10 минут", count -> {
            received[0] = count;
            finished.countDown();
        });
        long deadline = System.currentTimeMillis() + 3000L;
        while (finished.getCount() > 0 && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        assertEquals(0L, finished.getCount());
        assertEquals(3, received[0]);
        assertEquals(3, adapter.getCount());
    }
}
