package com.limelight.preferences;

import java.util.Objects;

import com.limelight.AppView;
import com.limelight.Game;
import com.limelight.ShortcutTrampoline;
import com.limelight.computers.ComputerManagerService;
import com.limelight.R;
import com.limelight.utils.Dialog;
import com.limelight.ui.pcs.AddPcModel;
import com.limelight.ui.pcs.AddPcScreenKt;
import com.limelight.utils.PcAdder;
import com.limelight.utils.UiHelper;

import android.app.AlertDialog;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;

import androidx.appcompat.app.AppCompatActivity;

/** Where an art:// link comes in: it starts an app, or asks whether to add the PC it names. */
public class AddComputerManually extends AppCompatActivity {

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        // Smaller on phones, at the Control Deck scale
        super.attachBaseContext(com.limelight.ui.DeckScale.activityBase(newBase));
    }
    private final AddPcModel model = new AddPcModel();
    private final PcAdder adder = new PcAdder(this, model, () -> model.setOpen(false));
    private boolean bound;
    private final ServiceConnection serviceConnection = new ServiceConnection() {
        public void onServiceConnected(ComponentName className, final IBinder binder) {
            bound = true;
            adder.start((ComputerManagerService.ComputerManagerBinder)binder);
        }

        public void onServiceDisconnected(ComponentName className) {
            adder.stop();
            bound = false;
        }
    };

    @Override
    protected void onStop() {
        super.onStop();

        Dialog.closeDialogs();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (bound) {
            adder.stop();
            unbindService(serviceConnection);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String action = getIntent().getAction();

        String server;
        String query;
        Uri data = getIntent().getData();
        if (Intent.ACTION_VIEW.equals(action) && data != null) {
            int port = data.getPort();

            if (port == -1) {
                String urlAction = data.getHost();
                if (Objects.equals(urlAction, "launch")) {
                    String hostUUID = data.getQueryParameter("host_uuid");
                    String hostName = data.getQueryParameter("host_name");
                    String appUUID = data.getQueryParameter("app_uuid");
                    String appName = data.getQueryParameter("app_name");
                    String appID = data.getQueryParameter("app_id");

                    Intent intent = new Intent(AddComputerManually.this, ShortcutTrampoline.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
                    intent.putExtra(AppView.UUID_EXTRA, hostUUID);
                    intent.putExtra(AppView.NAME_EXTRA, hostName);
                    intent.putExtra(Game.EXTRA_APP_UUID, appUUID);
                    intent.putExtra(Game.EXTRA_APP_NAME, appName);
                    intent.putExtra(Game.EXTRA_APP_ID, appID);

                    finish();

                    startActivity(intent);

                    return;
                }
            }

            server = data.getAuthority();
            query = data.getQuery();
        } else {
            query = null;
            server = null;
        }

        UiHelper.setLocale(this);

        // A deep link brings the address along
        if (server != null) {
            model.setHost(server);
        }

        AddPcScreenKt.showAddPcScreen(this, adder);
        UiHelper.notifyNewComposeRoot(this);

        // Bind to the ComputerManager service
        bindService(new Intent(AddComputerManually.this,
                    ComputerManagerService.class), serviceConnection, Service.BIND_AUTO_CREATE);


        // Check if we have been called from deep link
        if (data == null || server == null || query == null) {
            return;
        }

        if (!query.isEmpty()) {
            String hostName = data.getQueryParameter("name");
            if (hostName != null && !hostName.isEmpty()) {
                hostName = hostName + " (" + server + ")";
            } else {
                hostName = server;
            }

            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setTitle(R.string.pair_pc_confirm_title);
            builder.setMessage(getString(R.string.pair_pc_confirm_message, hostName));

            builder.setPositiveButton(getString(R.string.proceed), (dialog, which) -> {
                dialog.dismiss();
                finish();
                adder.add(server + '?' + query);
            });

            builder.setNegativeButton(getString(R.string.cancel), (dialog, which) -> dialog.dismiss());

            AlertDialog dialog = builder.create();
            dialog.show();
        }
    }
}
