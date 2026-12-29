package com.limelight;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.appcompat.app.AppCompatActivity;

import com.limelight.ui.settings.HelpModel;
import com.limelight.ui.settings.HelpScreenKt;
import com.limelight.utils.UiHelper;

public class HelpActivity extends AppCompatActivity {
    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(com.limelight.ui.UiScale.wrap(this, newBase));
    }

    private final HelpModel model = new HelpModel();
    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        // After the WebView: creating the first one in a process puts the system language back
        UiHelper.setLocale(this);

        // These allow the user to zoom the page
        webView.getSettings().setBuiltInZoomControls(true);
        webView.getSettings().setDisplayZoomControls(false);

        // This sets the view to display the whole page by default
        webView.getSettings().setUseWideViewPort(true);
        webView.getSettings().setLoadWithOverviewMode(true);

        // This allows the links to places on the same page to work
        webView.getSettings().setJavaScriptEnabled(true);

        // No screen of the app stretches at its ends
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                model.setLoading(true);
                model.setCanGoBack(view.canGoBack());
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                model.setShown(true);
                model.setLoading(false);
                model.setCanGoBack(view.canGoBack());
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                // A link to a place on the same page adds to the history without loading anything
                model.setCanGoBack(view.canGoBack());
            }
        });

        HelpScreenKt.showHelpScreen(this, webView, model, this::goBack);
        UiHelper.notifyNewComposeRoot(this);

        webView.loadUrl(getIntent().getData().toString());
    }

    /** Back goes back through the WebView history until no more history remains. */
    private void goBack() {
        if (webView.canGoBack()) {
            webView.goBack();
        }
        else {
            finish();
        }
    }
}
