package com.dhruvathaide.exifly.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.util.AttributeSet;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

import androidx.appcompat.widget.AppCompatTextView;
import androidx.core.math.MathUtils;

import com.dhruvathaide.exifly.R;

/** Text that can be covered by redaction bars, drawn one line after another. */
public final class RedactedTextView extends AppCompatTextView {

    private static final PathInterpolator SWEEP = new PathInterpolator(0.2f, 0f, 0f, 1f);
    private static final long LINE_MILLIS = 320;
    private static final long LINE_DELAY_MILLIS = 90;

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator animator;
    private long elapsed;

    public RedactedTextView(Context context, AttributeSet attributes) {
        super(context, attributes);
        bar.setColor(context.getColor(R.color.redaction));
    }

    /** Shows the text with or without its bars, with no animation. */
    public void setRedacted(boolean redacted) {
        stop();
        elapsed = redacted ? Long.MAX_VALUE : 0;
        invalidate();
    }

    /** Draws the bars across the text from the reading side. */
    public void redact() {
        stop();
        long total = LINE_MILLIS + LINE_DELAY_MILLIS * Math.max(0, getLineCount() - 1);
        animator = ValueAnimator.ofFloat(0, total).setDuration(total);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(animation -> {
            elapsed = animation.getAnimatedFraction() == 1
                    ? Long.MAX_VALUE : (long) (float) animation.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    private void stop() {
        if (animator != null) animator.cancel();
        animator = null;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) animator.end();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        Layout layout = getLayout();
        if (elapsed == 0 || layout == null) return;

        canvas.save();
        canvas.translate(getTotalPaddingLeft(), getTotalPaddingTop());
        for (int line = 0; line < layout.getLineCount(); line++) {
            float progress = MathUtils.clamp((elapsed - LINE_DELAY_MILLIS * line) / (float) LINE_MILLIS, 0f, 1f);
            if (progress == 0) break;
            float width = layout.getLineWidth(line) * SWEEP.getInterpolation(progress);
            boolean rightToLeft = layout.getParagraphDirection(line) == Layout.DIR_RIGHT_TO_LEFT;
            float left = rightToLeft ? layout.getLineRight(line) - width : layout.getLineLeft(line);
            float baseline = layout.getLineBaseline(line);
            canvas.drawRect(left, baseline + getPaint().ascent(), left + width, baseline + getPaint().descent(), bar);
        }
        canvas.restore();
    }
}
