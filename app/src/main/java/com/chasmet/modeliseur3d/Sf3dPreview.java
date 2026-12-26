package com.chasmet.modeliseur3d;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import androidx.appcompat.widget.AppCompatImageView;
import com.chasmet.modeliseur3d.model.TripoDetailRegion;

/** Draws on the preview canvas only. The activity owns the image and its lifetime. */
public final class Sf3dPreview extends AppCompatImageView {
    private final Paint checks = new Paint(), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF photo = new RectF(), box = new RectF();
    private final Path brackets = new Path();
    private final float dp;
    private TripoDetailRegion selection;
    private float[] landmarks;
    private boolean transparent;

    public Sf3dPreview(Context context) {
        super(context);
        dp = getResources().getDisplayMetrics().density;
        setScaleType(ScaleType.FIT_CENTER);
        setClipToOutline(true);
        // Keep one small tile independent of source resolution. Only the image area is patterned.
        int side = Math.max(2, Math.round(9 * dp));
        Bitmap tile = Bitmap.createBitmap(2 * side, 2 * side, Bitmap.Config.ARGB_8888);
        tile.eraseColor(0xfff7f9fb);
        Canvas pattern = new Canvas(tile);
        checks.setColor(0xffdbe4eb);
        pattern.drawRect(0, 0, side, side, checks);
        pattern.drawRect(side, side, 2 * side, 2 * side, checks);
        checks.setShader(new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);
    }

    public void cutout(boolean value) {
        if (transparent != value) {
            transparent = value;
            invalidate();
        }
    }

    public void region(TripoDetailRegion value) {
        if (selection != value) landmarks = null;
        selection = value;
        invalidate();
    }

    /** The eleven preview points are local to the selected region, not the whole bitmap. */
    public void guides(float[] anchors) {
        landmarks = anchors != null && anchors.length == 22 ? anchors.clone() : null;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        Drawable image = getDrawable();
        if (image == null || image.getBounds().isEmpty()) {
            super.onDraw(canvas);
            return;
        }
        // Follow ImageView's exact transform, including density, letterboxing and asymmetric padding.
        photo.set(image.getBounds());
        getImageMatrix().mapRect(photo);
        photo.offset(getPaddingLeft(), getPaddingTop());
        if (transparent) canvas.drawRect(photo, checks);
        super.onDraw(canvas);

        TripoDetailRegion r = selection;
        if (r == null || photo.isEmpty()) return;
        box.set(photo.left + photo.width() * r.left, photo.top + photo.height() * r.top,
                photo.left + photo.width() * r.right, photo.top + photo.height() * r.bottom);
        float shortest = Math.min(box.width(), box.height());
        float arm = Math.min(15 * dp, shortest * .27f);
        if (arm <= 0) return;
        brackets.rewind();
        corner(box.left, box.top, arm, arm);
        corner(box.right, box.top, -arm, arm);
        corner(box.right, box.bottom, -arm, -arm);
        corner(box.left, box.bottom, arm, -arm);

        float width = Math.min(3 * dp, arm * .55f);
        stroke.setColor(0xae082639);
        stroke.setStrokeWidth(width);
        canvas.drawRect(box, stroke);
        stroke.setStrokeWidth(width * 1.65f);
        canvas.drawPath(brackets, stroke);
        stroke.setColor(0xffe6fffa);
        stroke.setStrokeWidth(width * .43f);
        canvas.drawRect(box, stroke);
        stroke.setColor(0xff41f2d5);
        stroke.setStrokeWidth(width);
        canvas.drawPath(brackets, stroke);

        if (landmarks == null) return;
        float radius = Math.min(3.2f * dp, shortest * .045f);
        for (int i = 0; i < landmarks.length; i += 2) {
            float u = landmarks[i], v = landmarks[i + 1];
            if (!(u >= 0 && u <= 1 && v >= 0 && v <= 1)) continue;
            float x = box.left + u * box.width(), y = box.top + v * box.height();
            dot.setColor(0xe9101c28);
            canvas.drawCircle(x, y, radius, dot);
            dot.setColor(0xffffd66f);
            canvas.drawCircle(x, y, radius * .65f, dot);
        }
    }

    private void corner(float x, float y, float dx, float dy) {
        brackets.moveTo(x + dx, y);
        brackets.lineTo(x, y);
        brackets.lineTo(x, y + dy);
    }
}
