package com.chasmet.modeliseur3d;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.ImageView;
import com.chasmet.modeliseur3d.model.TripoDetailRegion;
import java.util.HashSet;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Sf3dPreviewTest {
    @Test public void fitsTheCutoutAndDrawsTheSelectionOnlyOnTheView() {
        Sf3dPreview view = new Sf3dPreview(new ContextThemeWrapper(
                RuntimeEnvironment.getApplication(), androidx.appcompat.R.style.Theme_AppCompat));
        Bitmap source = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        Bitmap screen = Bitmap.createBitmap(320, 250, Bitmap.Config.ARGB_8888);
        try {
            source.eraseColor(Color.TRANSPARENT);
            view.setImageBitmap(source);
            view.setPadding(20, 10, 20, 40);
            view.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(250, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, 320, 250);
            assertEquals(ImageView.ScaleType.FIT_CENTER, view.getScaleType());
            Canvas canvas = new Canvas(screen);
            view.cutout(true);
            view.draw(canvas);
            // The 100x200 photo fits at (110,10)..(210,210), centered in the padded area.
            assertEquals(0, Color.alpha(screen.getPixel(50, 50)));
            HashSet<Integer> shades = new HashSet<>();
            for(int y=15;y<205;y++)shades.add(screen.getPixel(150,y));
            assertTrue(shades.size()>=2);
            view.cutout(false);
            view.region(new TripoDetailRegion(.2f,.3f,.8f,.7f));
            screen.eraseColor(Color.TRANSPARENT);
            view.draw(canvas);
            assertTrue(Color.alpha(screen.getPixel(130,70))>0);
            assertTrue(Color.alpha(screen.getPixel(190,150))>0);
            assertEquals(0, Color.alpha(screen.getPixel(160,110)));
            assertEquals(0, Color.alpha(source.getPixel(20,60)));
            float[] guides = new float[22];
            java.util.Arrays.fill(guides, .5f);
            guides[0] = .25f; guides[1] = .75f;
            view.guides(guides);
            java.util.Arrays.fill(guides, 0f);
            screen.eraseColor(Color.TRANSPARENT);
            view.draw(canvas);
            assertTrue(Color.alpha(screen.getPixel(145,130))>0);
            assertTrue(Color.alpha(screen.getPixel(160,110))>0);
            assertEquals(0, Color.alpha(source.getPixel(35,120)));
            view.guides(null);
            screen.eraseColor(Color.TRANSPARENT);
            view.draw(canvas);
            assertEquals(0, Color.alpha(screen.getPixel(145,130)));
            view.region(null);
            screen.eraseColor(Color.TRANSPARENT);
            view.draw(canvas);
            assertEquals(0, Color.alpha(screen.getPixel(130,70)));
            view.setImageBitmap(null);
            assertFalse(source.isRecycled());
        } finally {
            source.recycle();
            screen.recycle();
        }
    }
}
