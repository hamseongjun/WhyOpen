package com.example.whyopen.setup;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.whyopen.AppPrefs;
import com.example.whyopen.R;
import com.example.whyopen.data.Reason;
import com.example.whyopen.data.ReasonPalette;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.stats.ReasonColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 이유 선택지 편집.
 *  - 팝업에 나오는 이유: 이름·색을 바꾸고, 손잡이를 잡고 끌어 순서를 옮기고, 숨길 수 있다 (최대 6개)
 *  - 숨긴 이유: 팝업에서만 빠지고 지난 통계에는 남는다. 다시 보이게 할 수 있다
 *  - 지우는 기능은 없다. 지우면 그 이유로 남긴 지난 기록이 '이유 없음'이 되기 때문
 */
public class ReasonsActivity extends AppCompatActivity {

    private UsageRepository repo;
    private List<Reason> all = new ArrayList<>();
    private final List<Reason> visible = new ArrayList<>();
    private final List<Reason> hidden = new ArrayList<>();

    /** 줄이 자리를 옮기는 움직임의 길이 */
    private static final long MOVE_MS = 150L;
    /** 줄이 나타나고 사라지는 움직임의 길이 */
    private static final long APPEAR_MS = 100L;
    /** 손을 놓았을 때 제자리로 들어가는 움직임: 남은 거리에 비례하되 이 범위 안에서 */
    private static final long SETTLE_MIN_MS = 40L;
    private static final long SETTLE_MAX_MS = 100L;
    /** 줄을 들어 올릴 때 그림자가 생기는 움직임의 길이 */
    private static final long LIFT_MS = 100L;
    /** 손을 놓은 뒤 그림자가 내려앉는 움직임의 길이 (줄이 들어가는 시간과 따로, 눈에 보일 만큼 길게) */
    private static final long DROP_SHADOW_MS = 200L;

    private ReasonAdapter adapter;
    private ItemTouchHelper dragHelper;
    private boolean dragging;          // 끄는 동안에는 DB에서 온 목록으로 덮어쓰지 않는다
    private ReasonColors colors = new ReasonColors(new ArrayList<>());

    private LinearLayout hiddenList;
    private View hiddenTitle, addRow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_reasons);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(true);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightNavigationBars(true);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.reasonsRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        RecyclerView visibleList = findViewById(R.id.reasonVisibleList);
        visibleList.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ReasonAdapter();
        visibleList.setAdapter(adapter);
        // 줄이 비켜나고 나타나고 사라지는 움직임을 기본값보다 빠르게 (0.25초 → 0.15초)
        DefaultItemAnimator animator = new DefaultItemAnimator();
        animator.setMoveDuration(MOVE_MS);
        animator.setChangeDuration(MOVE_MS);
        animator.setAddDuration(APPEAR_MS);
        animator.setRemoveDuration(APPEAR_MS);
        visibleList.setItemAnimator(animator);
        dragHelper = new ItemTouchHelper(new DragCallback());
        dragHelper.attachToRecyclerView(visibleList);

        addRow = findViewById(R.id.reasonAdd);
        addRow.setOnClickListener(v -> askName(null));
        hiddenList = findViewById(R.id.reasonHiddenList);
        hiddenTitle = findViewById(R.id.reasonHiddenTitle);
        findViewById(R.id.reasonsBack).setOnClickListener(v -> finish());

        repo = UsageRepository.getInstance(this);
        repo.observeReasons().observe(this, reasons -> {
            all = reasons;
            visible.clear();
            hidden.clear();
            for (Reason r : reasons) (r.hidden ? hidden : visible).add(r);
            colors = new ReasonColors(all);
            render();
        });
    }

    private void render() {
        LayoutInflater inflater = getLayoutInflater();

        // ---- 팝업에 나오는 이유: 바뀐 부분만 움직이며 반영한다 (끄는 중에는 건드리지 않는다) ----
        if (!dragging) adapter.show(visible);

        // 마지막 줄: 이유 추가 (꽉 찼으면 안내만)
        boolean full = visible.size() >= AppPrefs.MAX_REASONS;
        ((TextView) addRow.findViewById(R.id.addLabel)).setText(
                full ? getString(R.string.reasons_full, AppPrefs.MAX_REASONS) : getString(R.string.reasons_add));
        addRow.setAlpha(full ? 0.5f : 1f);
        addRow.setEnabled(!full);

        // ---- 숨긴 이유 ----
        hiddenTitle.setVisibility(hidden.isEmpty() ? View.GONE : View.VISIBLE);
        hiddenList.setVisibility(hidden.isEmpty() ? View.GONE : View.VISIBLE);
        hiddenList.removeAllViews();
        for (int i = 0; i < hidden.size(); i++) {
            final Reason reason = hidden.get(i);
            View row = inflater.inflate(R.layout.item_reason_hidden, hiddenList, false);
            row.findViewById(R.id.reasonColorDot).setBackground(circle(colors.colorOf(reason.id)));
            ((TextView) row.findViewById(R.id.reasonName)).setText(reason.label);
            row.findViewById(R.id.reasonShow).setOnClickListener(v -> show(reason));
            if (i == hidden.size() - 1) row.findViewById(R.id.reasonDivider).setVisibility(View.GONE);
            hiddenList.addView(row);
        }
    }

    // ---------- 동작 ----------

    private void hide(Reason reason) {
        if (visible.size() <= 1) {
            Toast.makeText(this, R.string.reasons_need_one, Toast.LENGTH_SHORT).show();
            return;
        }
        reason.hidden = true;
        repo.updateReason(reason);
    }

    private void show(Reason reason) {
        if (visible.size() >= AppPrefs.MAX_REASONS) {
            Toast.makeText(this, getString(R.string.reasons_full, AppPrefs.MAX_REASONS), Toast.LENGTH_SHORT).show();
            return;
        }
        repo.unhideReason(reason);
    }

    /** 이름 입력 창. reason이 null이면 새 이유 추가, 아니면 이름 바꾸기 */
    private void askName(Reason reason) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setMaxLines(1);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(AppPrefs.MAX_MEMO_LENGTH)});
        if (reason != null) {
            input.setText(reason.label);
            input.setSelection(input.getText().length());
        }
        FrameLayout box = new FrameLayout(this);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = dp(24);
        params.rightMargin = dp(24);
        params.topMargin = dp(8);
        box.addView(input, params);

        new MaterialAlertDialogBuilder(this)
                .setTitle(reason == null ? R.string.reasons_add : R.string.reasons_rename)
                .setView(box)
                .setPositiveButton(R.string.popup_save, (dialog, which) -> {
                    String text = input.getText().toString().trim();
                    if (text.isEmpty()) return;
                    for (Reason other : all) {
                        // 같은 이름이 이미 있으면 (자기 자신 말고) 만들지 않는다
                        if (other != reason && other.label != null && other.label.trim().equalsIgnoreCase(text)) {
                            Toast.makeText(this, R.string.reasons_duplicate, Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    if (reason == null) {
                        repo.addReason(text);
                    } else {
                        reason.label = text;
                        repo.updateReason(reason);
                    }
                })
                .setNegativeButton(R.string.settings_cancel, null)
                .show();
    }

    /** 색 고르기: 8가지 색을 두 줄로 보여 준다 */
    private void pickColor(Reason reason) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(dp(24), dp(16), dp(24), dp(8));

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.reasons_color_title)
                .setView(grid)
                .setNegativeButton(R.string.settings_cancel, null)
                .create();

        LinearLayout row = null;
        for (int i = 0; i < ReasonPalette.COLORS.length; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
            }
            final int color = ReasonPalette.COLORS[i];
            FrameLayout cell = new FrameLayout(this);
            View swatch = new View(this);
            GradientDrawable shape = circle(color);
            if (color == reason.color) {
                // 지금 쓰는 색은 진한 테두리로 표시
                shape.setStroke(dp(3), ContextCompat.getColor(this, R.color.app_ink));
            }
            swatch.setBackground(shape);
            cell.addView(swatch, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
            cell.setContentDescription(getString(R.string.reasons_color_number, i + 1));
            cell.setOnClickListener(v -> {
                reason.color = color;
                repo.updateReason(reason);
                dialog.dismiss();
            });
            row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        dialog.show();
    }

    // ---------- 끌어서 순서 바꾸는 목록 ----------

    /**
     * 화면에 그린 한 줄. 그릴 당시의 이름과 색을 따로 적어 둔다.
     * (이름·색을 바꾸면 Reason 객체가 먼저 바뀌므로, 적어 둔 값과 비교해야 "화면이 아직 옛 모습"인 걸 알 수 있다)
     */
    private static class Row {
        final Reason reason;
        final String label;
        final int color;

        Row(Reason reason, int color) {
            this.reason = reason;
            this.label = String.valueOf(reason.label);
            this.color = color;
        }
    }

    private class ReasonAdapter extends RecyclerView.Adapter<ReasonHolder> {

        final List<Row> items = new ArrayList<>();

        ReasonAdapter() {
            setHasStableIds(true);   // 줄마다 고유 번호가 있어야 옮길 때 자연스럽게 움직인다
        }

        /** 새 목록을 보여 준다. 이전 목록과 비교해 추가·삭제·이동을 움직임으로 보여 준다 */
        void show(List<Reason> next) {
            final List<Row> old = new ArrayList<>(items);
            final List<Row> now = new ArrayList<>();
            for (Reason r : next) now.add(new Row(r, colors.colorOf(r.id)));
            DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return old.size(); }
                @Override public int getNewListSize() { return now.size(); }
                @Override public boolean areItemsTheSame(int o, int n) {
                    return old.get(o).reason.id == now.get(n).reason.id;
                }
                @Override public boolean areContentsTheSame(int o, int n) {
                    Row a = old.get(o), b = now.get(n);
                    return a.color == b.color && a.label.equals(b.label);
                }
            });
            items.clear();
            items.addAll(now);
            diff.dispatchUpdatesTo(this);
        }

        @Override
        public long getItemId(int position) {
            return items.get(position).reason.id;
        }

        @NonNull
        @Override
        public ReasonHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ReasonHolder(getLayoutInflater().inflate(R.layout.item_reason_edit, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ReasonHolder h, int position) {
            final Row row = items.get(position);
            final Reason reason = row.reason;
            h.colorDot.setBackground(circle(row.color));
            h.color.setContentDescription(getString(R.string.reasons_color_for, reason.label));
            h.color.setOnClickListener(v -> pickColor(reason));
            h.name.setText(reason.label);
            h.name.setOnClickListener(v -> askName(reason));
            h.hide.setOnClickListener(v -> hide(reason));
            // 손잡이에 손가락이 닿는 순간부터 끌기 시작
            h.handle.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) dragHelper.startDrag(h);
                return false;
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static class ReasonHolder extends RecyclerView.ViewHolder {
        final View handle, color, colorDot, hide;
        final TextView name;

        ReasonHolder(View view) {
            super(view);
            handle = view.findViewById(R.id.reasonHandle);
            color = view.findViewById(R.id.reasonColor);
            colorDot = view.findViewById(R.id.reasonColorDot);
            name = view.findViewById(R.id.reasonName);
            hide = view.findViewById(R.id.reasonHide);
        }
    }

    /** 위아래로 끌어 옮기기. 놓는 순간 새 순서를 DB에 저장한다 */
    private class DragCallback extends ItemTouchHelper.SimpleCallback {

        private View lifted;              // 지금 들어 올린 줄
        private ObjectAnimator shadow;    // 그 줄의 그림자를 키우거나 줄이는 움직임

        DragCallback() {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean isLongPressDragEnabled() {
            return false;   // 손잡이로만 끈다 (줄을 길게 눌러도 끌리지 않게)
        }

        /**
         * 끄는 줄이 어느 줄과 자리를 바꿀지 고른다.
         * 기본 동작은 옆 줄을 거의 다 덮어야 바뀌어서, 옆 줄의 절반을 넘으면 바로 바뀌게 했다.
         * (대략 그 근처에서 손을 놓아도 이미 바뀌어 있도록)
         */
        @Override
        public RecyclerView.ViewHolder chooseDropTarget(@NonNull RecyclerView.ViewHolder selected,
                                                        @NonNull List<RecyclerView.ViewHolder> targets,
                                                        int curX, int curY) {
            int restTop = selected.itemView.getTop();            // 끄는 줄의 '원래 자리'
            int dragTop = curY;                                  // 손가락을 따라온 지금 위치
            int dragBottom = curY + selected.itemView.getHeight();
            int slop = dp(4);   // 절반 근처에서 왔다 갔다 떨리지 않게 두는 작은 여유

            RecyclerView.ViewHolder best = null;
            for (RecyclerView.ViewHolder target : targets) {
                View v = target.itemView;
                int half = v.getTop() + v.getHeight() / 2;
                if (dragTop > restTop && v.getTop() > restTop) {
                    // 아래로 끄는 중: 끄는 줄의 아래쪽 끝이 아랫줄의 절반을 넘었는가
                    if (dragBottom > half + slop && (best == null || v.getTop() > best.itemView.getTop())) best = target;
                } else if (dragTop < restTop && v.getTop() < restTop) {
                    // 위로 끄는 중: 끄는 줄의 위쪽 끝이 윗줄의 절반을 넘었는가
                    if (dragTop < half - slop && (best == null || v.getTop() < best.itemView.getTop())) best = target;
                }
            }
            return best;
        }

        /** 절반을 넘는지는 위에서 직접 판단하므로, 조금만 움직여도 바로 확인을 시작하게 한다 */
        @Override
        public float getMoveThreshold(@NonNull RecyclerView.ViewHolder holder) {
            return 0.1f;
        }

        /**
         * 손을 놓았을 때 줄이 제자리로 들어가는 시간.
         * 남은 거리가 짧으면 그만큼 짧게 해서, 거의 다 온 줄이 굼뜨게 들어가는 느낌을 없앤다.
         */
        @Override
        public long getAnimationDuration(@NonNull RecyclerView list, int animationType,
                                         float animateDx, float animateDy) {
            float rows = Math.abs(animateDy) / dp(60);   // 줄 높이 기준으로 몇 줄만큼 남았는가
            return Math.max(SETTLE_MIN_MS, (long) (SETTLE_MAX_MS * Math.min(1f, rows)));
        }

        /** 그림자를 부드럽게 키우거나 줄인다 (뚝 끊겨 사라지지 않게) */
        private void animateShadow(final View row, float to, long duration, final boolean cleanUpAtEnd) {
            if (shadow != null) {
                shadow.removeAllListeners();   // 이전 움직임의 뒷정리가 지금 줄을 건드리지 않게
                shadow.cancel();
            }
            shadow = ObjectAnimator.ofFloat(row, View.TRANSLATION_Z, to);
            shadow.setDuration(duration);
            if (cleanUpAtEnd) {
                // 그림자가 다 내려앉은 뒤에야 흰 바탕을 뗀다 (바탕을 먼저 떼면 그림자가 한 번에 사라진다)
                shadow.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        row.setTranslationZ(0f);
                        row.setBackground(null);
                    }
                });
            }
            shadow.start();
        }

        @Override
        public boolean onMove(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder from,
                              @NonNull RecyclerView.ViewHolder to) {
            int a = from.getBindingAdapterPosition();
            int b = to.getBindingAdapterPosition();
            if (a < 0 || b < 0) return false;
            adapter.items.add(b, adapter.items.remove(a));
            adapter.notifyItemMoved(a, b);
            return true;
        }

        @Override
        public void onSelectedChanged(RecyclerView.ViewHolder holder, int state) {
            super.onSelectedChanged(holder, state);
            if (state == ItemTouchHelper.ACTION_STATE_DRAG && holder != null) {
                dragging = true;
                // 들어 올린 줄은 흰 바탕에 그림자를 줘서 떠 있는 것처럼 보이게
                lifted = holder.itemView;
                lifted.setBackgroundColor(ContextCompat.getColor(ReasonsActivity.this, R.color.app_card));
                animateShadow(lifted, dp(6), LIFT_MS, false);
            } else if (state == ItemTouchHelper.ACTION_STATE_IDLE && lifted != null) {
                // 손을 놓는 순간부터 그림자가 천천히 내려앉는다 (줄이 먼저 제자리에 닿아도 끝까지 이어진다)
                animateShadow(lifted, 0f, DROP_SHADOW_MS, true);
                lifted = null;
            }
        }

        @Override
        public void clearView(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder holder) {
            super.clearView(list, holder);
            // 그림자와 흰 바탕은 그림자 움직임이 끝날 때 스스로 정리된다
            dragging = false;
            saveOrder();
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) { }
    }

    /** 화면의 순서대로 순서 번호를 다시 매겨 저장한다 (원래 쓰던 번호들을 작은 것부터 차례로 나눠 준다) */
    private void saveOrder() {
        List<Reason> ordered = new ArrayList<>();
        for (Row row : adapter.items) ordered.add(row.reason);
        List<Integer> numbers = new ArrayList<>();
        for (Reason r : ordered) numbers.add(r.sortOrder);
        Collections.sort(numbers);
        boolean changed = false;
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i).sortOrder != numbers.get(i)) changed = true;
            ordered.get(i).sortOrder = numbers.get(i);
        }
        if (changed) repo.updateReasons(ordered);
    }

    // ---------- 도우미 ----------

    private static GradientDrawable circle(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        return shape;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
