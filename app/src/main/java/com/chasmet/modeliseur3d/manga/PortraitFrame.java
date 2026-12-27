package com.chasmet.modeliseur3d.manga;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

/** The editor and the neural input share a single 512 px coordinate system. */
public final class PortraitFrame extends View {
    private static final int SIDE = 512;
    private static final float EYES_X = 256f, EYES_Y = 128f;
    private final RectF guide = new RectF(192f, 55.5f, 320f, 200.5f);
    private final RectF destination = new RectF();
    private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DashPathEffect dashes = new DashPathEffect(new float[]{11f, 7f}, 0f);
    private final int maxSide;
    private Bitmap portrait;
    private boolean example;
    private Runnable onChange;
    private float fittedWidth, fittedHeight, zoom = 1f;
    private float lastX, lastY, lastSpan;
    private boolean moved;

    public PortraitFrame(Context context, AttributeSet attrs) {
        super(context, attrs);
        maxSide = Math.round(350 * getResources().getDisplayMetrics().density);
        stroke.setStyle(Paint.Style.STROKE);
        setFocusable(true);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = resolveSize(maxSide, widthSpec);
        setMeasuredDimension(width, resolveSize(Math.min(width, maxSide), heightSpec));
    }

    private float side() {
        return Math.min(maxSide, Math.min(getWidth(), getHeight()));
    }

    /** The caller retains ownership of source. Null clears the editor. */
    public void setPortrait(Bitmap source) {
        example = false;
        portrait = source;
        if (source != null) {
            float scale = (float) SIDE / Math.max(source.getWidth(), source.getHeight());
            fittedWidth = source.getWidth() * scale;
            fittedHeight = source.getHeight() * scale;
            fit();
        }
        invalidate();
    }

    public void setOnFrameChangedListener(Runnable listener) {
        onChange = listener;
    }

    private void fit() {
        if (example) {
            zoom = 496f / SIDE;
            destination.set(13, 17, 509, 513);
            return;
        }
        zoom = 1f;
        float left = (SIDE - fittedWidth) / 2f;
        float top = EYES_Y - fittedHeight / 4f;
        destination.set(left, top, left + fittedWidth, top + fittedHeight);
    }

    public void setExample(Bitmap demo) {
        setPortrait(demo);
        example = true;
        resetFrame();
    }

    public void resetFrame() {
        if (portrait == null) return;
        fit();
        changed();
    }

    /** Button zoom keeps the eyes fixed while the user adjusts face size. */
    public void zoom(float factor) {
        if (portrait != null && factor > 0) transform(EYES_X, EYES_Y, 0, 0, factor);
    }

    private void transform(float anchorX, float anchorY, float dx, float dy, float factor) {
        float next = Math.max(0.35f, Math.min(8f, zoom * factor));
        float scale = next / zoom;
        float left = anchorX + dx + (destination.left - anchorX) * scale;
        float top = anchorY + dy + (destination.top - anchorY) * scale;
        float w = fittedWidth * next, h = fittedHeight * next;
        // Keep the eye target inside the source, even at the edge of a pinch.
        left = Math.max(EYES_X - w, Math.min(EYES_X, left));
        top = Math.max(EYES_Y - h, Math.min(EYES_Y, top));
        if (zoom == next && destination.left == left && destination.top == top) return;
        zoom = next;
        destination.set(left, top, left + w, top + h);
        changed();
    }

    private void changed() {
        invalidate();
        if (onChange != null) onChange.run();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float edge = side();
        if (edge <= 0) return;
        int checkpoint = canvas.save();
        canvas.translate((getWidth() - edge) / 2f, (getHeight() - edge) / 2f);
        canvas.scale(edge / SIDE, edge / SIDE);
        canvas.clipRect(0, 0, SIDE, SIDE);
        canvas.drawColor(0xFFE7EEFA);
        if (portrait != null) {
            canvas.drawBitmap(portrait, null, destination, imagePaint);
            stroke.setPathEffect(null);
            stroke.setStrokeWidth(5f);
            stroke.setColor(0xC010283D);
            canvas.drawOval(guide, stroke);
            stroke.setPathEffect(dashes);
            stroke.setStrokeWidth(3f);
            stroke.setColor(Color.WHITE);
            canvas.drawOval(guide, stroke);
        }
        canvas.restoreToCount(checkpoint);
    }

    public Bitmap snapshot() {
        if (portrait == null) throw new IllegalStateException("Choisis un portrait.");
        Bitmap result = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        new Canvas(result).drawBitmap(portrait, null, destination, imagePaint);
        return result;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        float edge = side();
        if (!isEnabled() || portrait == null || edge <= 0) return false;
        int action = event.getActionMasked();
        float startX = (getWidth() - edge) / 2f, startY = (getHeight() - edge) / 2f;
        if (action == MotionEvent.ACTION_DOWN) {
            if (event.getX() < startX || event.getX() > startX + edge ||
                    event.getY() < startY || event.getY() > startY + edge) return false;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            moved = false;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            if (!moved && action == MotionEvent.ACTION_UP) performClick();
            return true;
        }

        // Rebase the gesture on every pointer change to avoid a jump when lifting a finger.
        int skip = action == MotionEvent.ACTION_POINTER_UP ? event.getActionIndex() : -1;
        int first = skip == 0 ? 1 : 0;
        int second = first + 1;
        if (second == skip) second++;
        float x = event.getX(first), y = event.getY(first), span = 0f;
        if (second < event.getPointerCount()) {
            float dx = event.getX(second) - x, dy = event.getY(second) - y;
            span = (float) Math.hypot(dx, dy);
            x += dx / 2f;
            y += dy / 2f;
            moved = true;
        }
        x = (x - startX) * SIDE / edge;
        y = (y - startY) * SIDE / edge;
        if (action == MotionEvent.ACTION_MOVE) {
            moved = true;
            transform(lastX, lastY, x - lastX, y - lastY,
                    span > 8f && lastSpan > 8f ? span / lastSpan : 1f);
        }
        lastX = x;
        lastY = y;
        lastSpan = span;
        return true;
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        // Plain arrows remain available for keyboard navigation out of this editor.
        if (event.isShiftPressed() && isEnabled() && portrait != null) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_LEFT: transform(0, 0, -6, 0, 1); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: transform(0, 0, 6, 0, 1); return true;
                case KeyEvent.KEYCODE_DPAD_UP: transform(0, 0, 0, -6, 1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: transform(0, 0, 0, 6, 1); return true;
                default: break;
            }
        }
        return super.onKeyDown(keyCode, event);
    }
}
