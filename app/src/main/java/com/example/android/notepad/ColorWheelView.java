package com.example.android.notepad;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * 代码的功能
 * HSV颜色圆盘选择控件：通过角度选择色相，半径选择饱和度，外部滑条控制亮度
 */
public class ColorWheelView extends View {
    private Bitmap cache;
    private Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float value = 1f; // 亮度 [0,1]
    private int selectedColor = Color.parseColor("#607D8B");
    private float selX = 0, selY = 0; // 选择点相对中心坐标
    private OnColorChangedListener listener;

    public interface OnColorChangedListener { void onColorChanged(int color); }

    public ColorWheelView(Context ctx) { super(ctx); init(); }
    public ColorWheelView(Context ctx, AttributeSet attrs) { super(ctx, attrs); init(); }

    /**
     * 代码的功能
     * 初始化画笔与层类型（避免硬件加速造成着色异常）
     */
    private void init() {
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    /**
     * 代码的功能
     * 设置亮度并重建位图
     */
    public void setBrightness(float v) {
        if (v < 0f) v = 0f; if (v > 1f) v = 1f; value = v;
        buildCache();
        invalidate();
    }

    public int getSelectedColor() { return selectedColor; }
    public void setOnColorChangedListener(OnColorChangedListener l) { this.listener = l; }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        buildCache();
    }

    /**
     * 代码的功能
     * 构建颜色圆盘的缓存位图（HSV 映射）
     */
    private void buildCache() {
        int w = getWidth(); int h = getHeight();
        if (w <= 0 || h <= 0) return;
        int size = Math.min(w, h);
        cache = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);

        int cx = size / 2; int cy = size / 2; float r = size / 2f - 1f;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - cx; float dy = y - cy;
                float dist = (float)Math.sqrt(dx*dx + dy*dy);
                if (dist <= r) {
                    float sat = dist / r;
                    float hue = (float)Math.toDegrees(Math.atan2(dy, dx));
                    if (hue < 0) hue += 360f;
                    float[] hsv = new float[]{hue, sat, value};
                    int c = Color.HSVToColor(hsv);
                    cache.setPixel(x, y, c);
                } else {
                    cache.setPixel(x, y, Color.TRANSPARENT);
                }
            }
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (cache != null) {
            int left = (getWidth() - cache.getWidth())/2;
            int top = (getHeight() - cache.getHeight())/2;
            canvas.drawBitmap(cache, left, top, null);
        }
        // 绘制选择指示器
        if (cache != null) {
            int size = cache.getWidth(); int cx = getWidth()/2; int cy = getHeight()/2;
            float r = size/2f - 1f;
            float px = cx + selX * r; float py = cy + selY * r;
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3f); paint.setColor(Color.WHITE);
            canvas.drawCircle(px, py, 12f, paint);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int size = cache != null ? cache.getWidth() : Math.min(getWidth(), getHeight());
        int cx = getWidth()/2; int cy = getHeight()/2; float r = size/2f - 1f;
        float dx = e.getX() - cx; float dy = e.getY() - cy;
        float dist = (float)Math.sqrt(dx*dx + dy*dy);
        if (dist > r) return true; // 忽略圆外触摸
        selX = dx / r; selY = dy / r;
        float sat = Math.min(1f, dist / r);
        float hue = (float)Math.toDegrees(Math.atan2(dy, dx)); if (hue < 0f) hue += 360f;
        selectedColor = Color.HSVToColor(new float[]{hue, sat, value});
        if (listener != null) listener.onColorChanged(selectedColor);
        invalidate();
        return true;
    }
}

