package com.example.whyopen.popup;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.provider.Settings;
import android.text.InputFilter;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.annotation.RequiresApi;

import com.example.whyopen.AppPrefs;
import com.example.whyopen.R;
import com.example.whyopen.data.Reason;
import com.example.whyopen.data.UsageRepository;

import java.util.List;

/**
 * 이유 팝업. 추적 앱이 켜지면 그 앱 위에 뜨는 작은 창이다.
 *  - 선택지를 한 번 누르면 바로 저장하고 닫힌다
 *  - 직접 쓰기: 맞는 선택지가 없을 때 짧은 글로 적는다 (원하면 다음부터 선택지로 추가)
 *  - 건너뛰기: 이유 없이 닫는다 (기록은 '이유 없음'으로 남는다)
 *  - 일시정지: 이번 실행은 기록하지 않고, 정해진 시간 동안 팝업과 기록을 멈춘다
 *  - 뒤로 가기: 선택지 화면에서는 앱을 켜지 않고 홈 화면으로 나간다 (이번 실행은 기록하지 않는다)
 *               직접 쓰기 화면에서는 선택지 화면으로 돌아간다
 *  - 팝업에 답하지 않은 채 홈 버튼 등으로 앱을 나가면 서비스가 팝업을 닫고, 이번 실행은 기록하지 않는다
 *
 * 화면(Activity)이 아니라 서비스가 WindowManager로 직접 띄우는 창이라서,
 * 모든 메서드는 메인 스레드에서 불러야 한다.
 */
public class ReasonPopup {

    private static final String TAG = "ReasonPopup";

    public interface Listener {
        /** '일시정지'를 눌렀을 때 */
        void onPauseRequested(long sessionId);

        /** 선택지 화면에서 뒤로 가기를 눌렀을 때: 앱을 켜지 않고 나가겠다는 뜻 */
        void onLeaveRequested(long sessionId);
    }

    private final Context appContext;
    /** 팝업은 기기 테마(다크 모드)와 상관없이 항상 밝은 카드로 보여 준다 */
    private final Context themed;
    private final WindowManager windowManager;
    private final UsageRepository repo;
    private final Listener listener;

    private RootLayout root;       // 떠 있지 않으면 null
    private int requestToken;      // show() 뒤에 dismiss()가 불리면 늦게 도착한 결과를 버리기 위한 번호
    private long activeSessionId = -1L;   // 아직 답을 기다리는 세션. 없으면 -1

    // 떠 있는 동안의 상태
    private long sessionId;
    private List<Reason> reasons;
    private View card, panelChoose, panelWrite;
    private EditText etMemo;
    private CheckBox cbAddOption;

    public ReasonPopup(Context context, UsageRepository repo, Listener listener) {
        this.appContext = context.getApplicationContext();
        this.themed = new ContextThemeWrapper(appContext, android.R.style.Theme_DeviceDefault_Light);
        this.windowManager = (WindowManager) appContext.getSystemService(Context.WINDOW_SERVICE);
        this.repo = repo;
        this.listener = listener;
    }

    /** 팝업이 답을 기다리고 있는 세션의 id. 답했거나 떠 있지 않으면 -1 */
    public long activeSessionId() {
        return activeSessionId;
    }

    public boolean isShowing() {
        return root != null;
    }

    /** 이유 선택지를 DB에서 읽은 뒤 팝업을 띄운다 */
    public void show(long sessionId, String appLabel) {
        dismiss();
        activeSessionId = sessionId;
        final int token = ++requestToken;
        repo.getReasons(list -> {
            if (token != requestToken) return;   // 그 사이에 앱을 나갔음
            attach(sessionId, appLabel, list);
        });
    }

    /** 저장하지 않고 닫는다 */
    public void dismiss() {
        requestToken++;
        activeSessionId = -1L;
        if (root == null) return;
        try {
            windowManager.removeViewImmediate(root);
        } catch (RuntimeException e) {
            Log.w(TAG, "팝업을 닫지 못함", e);
        }
        root = null;
    }

    // =====================================================================
    // 창 만들기
    // =====================================================================

    private void attach(long sessionId, String appLabel, List<Reason> reasonList) {
        if (!Settings.canDrawOverlays(appContext)) {
            // 권한이 꺼졌으면 띄울 수 없다. 묻지 못했으니 '답을 기다리는 중'도 아니다 (이 실행은 그대로 기록된다)
            activeSessionId = -1L;
            return;
        }

        this.sessionId = sessionId;
        this.reasons = reasonList;

        RootLayout layout = new RootLayout(themed);
        LayoutInflater.from(themed).inflate(R.layout.popup_reason, layout, true);

        card = layout.findViewById(R.id.popupCard);
        panelChoose = layout.findViewById(R.id.panelChoose);
        panelWrite = layout.findViewById(R.id.panelWrite);
        etMemo = layout.findViewById(R.id.etMemo);
        cbAddOption = layout.findViewById(R.id.cbAddOption);

        ((TextView) layout.findViewById(R.id.tvApp))
                .setText(appContext.getString(R.string.popup_app_opened, appLabel));

        buildReasonGrid(layout.findViewById(R.id.reasonRows));

        TextView btnPause = layout.findViewById(R.id.btnPause);
        btnPause.setText(appContext.getString(R.string.popup_pause, AppPrefs.getPauseMinutes(appContext)));
        btnPause.setOnClickListener(v -> {
            long id = this.sessionId;
            dismiss();
            listener.onPauseRequested(id);
        });

        layout.findViewById(R.id.btnSkip).setOnClickListener(v -> {
            repo.skipReason(this.sessionId);
            dismiss();
        });

        // ---- 직접 쓰기 ----
        etMemo.setFilters(new InputFilter[]{new InputFilter.LengthFilter(AppPrefs.MAX_MEMO_LENGTH)});
        etMemo.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                saveWritten();
                return true;
            }
            return false;
        });
        // 선택지가 이미 최대 개수면 '선택지로 추가'는 보여 주지 않는다
        cbAddOption.setVisibility(reasonList.size() < AppPrefs.MAX_REASONS ? View.VISIBLE : View.GONE);
        layout.findViewById(R.id.btnBack).setOnClickListener(v -> showChooseMode());
        layout.findViewById(R.id.btnSave).setOnClickListener(v -> saveWritten());

        positionCard(false);

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,   // 다른 앱 위에 표시
                WindowManager.LayoutParams.FLAG_DIM_BEHIND,            // 뒤 화면을 어둡게
                PixelFormat.TRANSLUCENT);
        params.dimAmount = 0.5f;
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        params.setTitle("WhyOpen");

        try {
            windowManager.addView(layout, params);
            root = layout;
        } catch (RuntimeException e) {
            Log.w(TAG, "팝업을 띄우지 못함", e);
            root = null;
            activeSessionId = -1L;
        }
    }

    /** 이유 선택지를 고정된 순서로 한 줄에 두 개씩 놓는다. 마지막 칸은 '+ 직접 쓰기' */
    private void buildReasonGrid(LinearLayout rows) {
        LayoutInflater inflater = LayoutInflater.from(themed);
        int gap = dp(8);
        int cellCount = reasons.size() + 1;
        LinearLayout row = null;
        for (int i = 0; i < cellCount; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(themed);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rowParams.topMargin = gap;
                rows.addView(row, rowParams);
            }
            TextView chip = (TextView) inflater.inflate(R.layout.item_reason_chip, row, false);
            LinearLayout.LayoutParams chipParams = (LinearLayout.LayoutParams) chip.getLayoutParams();
            if (i % 2 == 1) chipParams.leftMargin = gap;

            if (i < reasons.size()) {
                final Reason reason = reasons.get(i);
                chip.setText(reason.label);
                chip.setOnClickListener(v -> {
                    repo.saveReason(sessionId, reason.id, null);   // 한 번 누르면 바로 저장
                    dismiss();
                });
            } else {
                chip.setText(R.string.popup_write);
                chip.setBackgroundResource(R.drawable.bg_reason_chip_outline);
                chip.setOnClickListener(v -> showWriteMode());
            }
            row.addView(chip);
        }
        // 칸이 홀수 개면 마지막 줄 오른쪽을 빈칸으로 채워 폭을 맞춘다
        if (cellCount % 2 == 1 && row != null) {
            View filler = new View(themed);
            LinearLayout.LayoutParams fillerParams = new LinearLayout.LayoutParams(0, 1, 1f);
            fillerParams.leftMargin = gap;
            row.addView(filler, fillerParams);
        }
    }

    /** 카드 위치. 글을 쓸 때는 키보드에 가리지 않게 화면 위쪽으로 올린다 */
    private void positionCard(boolean writing) {
        int screenWidth = appContext.getResources().getDisplayMetrics().widthPixels;
        int width = Math.min(screenWidth - dp(48), dp(360));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                width, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (writing) {
            params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            params.topMargin = dp(72);
        } else {
            params.gravity = Gravity.CENTER;
        }
        card.setLayoutParams(params);
    }

    // =====================================================================
    // 직접 쓰기
    // =====================================================================

    private void showWriteMode() {
        panelChoose.setVisibility(View.GONE);
        panelWrite.setVisibility(View.VISIBLE);
        positionCard(true);
        etMemo.requestFocus();
        etMemo.post(() -> {
            InputMethodManager imm = (InputMethodManager) appContext.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(etMemo, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private void showChooseMode() {
        InputMethodManager imm = (InputMethodManager) appContext.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etMemo.getWindowToken(), 0);
        panelWrite.setVisibility(View.GONE);
        panelChoose.setVisibility(View.VISIBLE);
        positionCard(false);
    }

    private void saveWritten() {
        final String text = etMemo.getText().toString().trim();
        if (text.isEmpty()) {
            etMemo.setError(appContext.getString(R.string.popup_write_empty));
            return;
        }
        final long id = sessionId;

        // 이미 있는 선택지와 같은 글이면 그 선택지를 고른 것으로 저장한다
        for (Reason reason : reasons) {
            if (reason.label != null && reason.label.trim().equalsIgnoreCase(text)) {
                repo.saveReason(id, reason.id, null);
                dismiss();
                return;
            }
        }

        if (cbAddOption.getVisibility() == View.VISIBLE && cbAddOption.isChecked()) {
            // 새 선택지를 만들고, 이번 기록은 그 선택지를 고른 것으로 저장한다
            repo.addReason(text, newReasonId -> repo.saveReason(id, newReasonId, null));
        } else {
            // 이번 한 번만: 선택지 없이 글만 남긴다
            repo.saveMemoOnly(id, text);
        }
        dismiss();
    }

    private void onBackPressed() {
        if (panelWrite != null && panelWrite.getVisibility() == View.VISIBLE) {
            // 직접 쓰기 화면: 선택지 화면으로 돌아간다
            showChooseMode();
        } else {
            // 선택지 화면: 앱을 켜지 않고 나간다 (기록은 서비스가 지운다)
            long id = sessionId;
            dismiss();
            listener.onLeaveRequested(id);
        }
    }

    private int dp(int value) {
        return Math.round(value * appContext.getResources().getDisplayMetrics().density);
    }

    // =====================================================================
    // 뒤로 가기를 받기 위한 바깥 틀
    // =====================================================================

    private final class RootLayout extends FrameLayout {

        private Object backCallback;   // Android 13 이상에서만 사용

        RootLayout(Context context) {
            super(context);
        }

        /** Android 12 이하: 뒤로 가기 키가 여기로 온다 */
        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) onBackPressed();
                return true;
            }
            return super.dispatchKeyEvent(event);
        }

        /** Android 13 이상: 뒤로 가기 동작을 따로 등록해야 받을 수 있다 */
        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                backCallback = BackApi33.register(this, ReasonPopup.this::onBackPressed);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backCallback != null) {
                BackApi33.unregister(this, backCallback);
                backCallback = null;
            }
            super.onDetachedFromWindow();
        }
    }

    /** Android 13에 새로 생긴 클래스를 쓰는 코드는 따로 모아 둔다 (낮은 버전에서 읽히지 않게) */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static final class BackApi33 {

        static Object register(View view, Runnable onBack) {
            OnBackInvokedDispatcher dispatcher = view.findOnBackInvokedDispatcher();
            if (dispatcher == null) return null;
            OnBackInvokedCallback callback = onBack::run;
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            return callback;
        }

        static void unregister(View view, Object callback) {
            OnBackInvokedDispatcher dispatcher = view.findOnBackInvokedDispatcher();
            if (dispatcher != null) {
                dispatcher.unregisterOnBackInvokedCallback((OnBackInvokedCallback) callback);
            }
        }
    }
}
