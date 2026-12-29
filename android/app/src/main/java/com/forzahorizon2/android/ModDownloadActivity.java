package com.forzahorizon2.android;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.CookieManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import static com.forzahorizon2.android.AppLanguage.tr;

/**
 * The car mod's official download page inside the app. The player taps the page's own download button (the site asks
 * for a real browser and a person); the file it answers with is not opened here but handed to CarModSetup.
 */
public final class ModDownloadActivity extends Activity {
    static final String PAGE = "https://www.mediafire.com/file/ftm1ylxlzhwew1k/Forza+Horizon+XE+mod+v1.2+BETA.7z";
    static final String EXTRA_URL = "url", EXTRA_USER_AGENT = "user_agent", EXTRA_COOKIES = "cookies";

    private WebView web;
    private LinearLayout failure;  // in the page's place when it does not open
    private TextView failureText;

    /** The only site this browser goes to: its ads lead elsewhere. */
    static boolean allowed(Uri uri) {
        String host = uri.getHost();
        return "https".equals(uri.getScheme()) && host != null &&
                (host.equals("mediafire.com") || host.endsWith(".mediafire.com"));
    }

    /**
     * Whether the system keeps this app off a network that works: LineageOS, for one, has a switch per app, and the
     * INTERNET permission stays granted with it off.
     */
    @SuppressWarnings("deprecation")  // the only one that answers at once and tells "blocked" from "no network"
    static boolean networkBlocked(Context context) {
        NetworkInfo network = context.getSystemService(ConnectivityManager.class).getActiveNetworkInfo();
        return network != null && network.getDetailedState() == NetworkInfo.DetailedState.BLOCKED;
    }

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(AppLanguage.wrap(base));
    }

    @SuppressLint("SetJavaScriptEnabled")  // the page does not work without it; nothing of the app is exposed to it
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        float density = getResources().getDisplayMetrics().density;
        int pad = Math.round(12 * density);

        TextView hint = new TextView(this);
        hint.setText(tr(R.string.car_mod_page_hint));
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(14);
        Button close = new Button(this);
        close.setText(tr(R.string.cancel));
        close.setOnClickListener(v -> finish());
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(pad, 0, pad, 0);
        bar.addView(hint, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(close);

        web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);  // the site's check for a real browser
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return request.isForMainFrame() && !allowed(request.getUrl());
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) showFailure(error.getDescription());
            }
        });
        web.setDownloadListener((url, userAgent, disposition, type, length) -> {
            if (!allowed(Uri.parse(url))) return;
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_URL, url).putExtra(EXTRA_USER_AGENT, userAgent)
                    .putExtra(EXTRA_COOKIES, CookieManager.getInstance().getCookie(url)));
            finish();
        });

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.BLACK);
        page.addView(bar);
        page.addView(web, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        page.setOnApplyWindowInsetsListener((View v, WindowInsets insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        failureText = new TextView(this);
        failureText.setTextColor(Color.WHITE);
        failureText.setTextSize(15);
        Button retry = new Button(this);
        retry.setText(tr(R.string.car_mod_page_retry));
        retry.setOnClickListener(v -> load());
        Button browser = new Button(this);
        browser.setText(tr(R.string.car_mod_page_browser));
        browser.setOnClickListener(v -> openBrowser());
        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(0, pad, 0, 0);
        buttons.addView(retry);
        buttons.addView(browser);
        failure = new LinearLayout(this);
        failure.setOrientation(LinearLayout.VERTICAL);
        failure.setPadding(2 * pad, 2 * pad, 2 * pad, pad);
        failure.addView(failureText);
        failure.addView(buttons);
        page.addView(failure, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(page);
        load();
    }

    private void load() {
        failure.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
        web.loadUrl(PAGE);
    }

    private void showFailure(CharSequence error) {
        failureText.setText(tr(networkBlocked(this) ? R.string.network_blocked_message
                : R.string.car_mod_page_failed) + "\n\n" + error);
        web.setVisibility(View.GONE);
        failure.setVisibility(View.VISIBLE);
    }

    private void openBrowser() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PAGE)));
        } catch (ActivityNotFoundException e) {
            failureText.setText(PAGE);
        }
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}
