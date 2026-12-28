package com.limelight.utils;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.concurrent.LinkedBlockingQueue;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

import com.limelight.ui.status.Notice;
import com.limelight.PcView;
import com.limelight.R;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.ui.pcs.AddPcActions;
import com.limelight.ui.pcs.AddPcModel;

/**
 * Adds a PC by its address: what is behind the window that asks for it, on the PC list and for an art:// link.
 * What was typed waits until {@link #start} brings the service. Main thread only.
 */
public class PcAdder implements AddPcActions {
    private final Activity activity;
    private final AddPcModel model;
    private final Runnable close;
    private final LinkedBlockingQueue<String> computersToAdd = new LinkedBlockingQueue<>();
    private ComputerManagerService.ComputerManagerBinder managerBinder;
    private Thread addThread;
    /** The window is closed: nobody waits for the result any more. */
    private volatile boolean cancelled;
    private String asked;

    /** @param close takes the window away: it was cancelled, or the PC is added */
    public PcAdder(Activity activity, AddPcModel model, Runnable close) {
        this.activity = activity;
        this.model = model;
        this.close = close;
    }

    public AddPcModel getModel() {
        return model;
    }

    private boolean isWrongSubnetSiteLocalAddress(String address) {
        try {
            InetAddress targetAddress = InetAddress.getByName(address);
            if (!(targetAddress instanceof Inet4Address) || !targetAddress.isSiteLocalAddress()) {
                return false;
            }

            // We have a site-local address. Look for a matching local interface.
            for (NetworkInterface iface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InterfaceAddress addr : iface.getInterfaceAddresses()) {
                    if (!(addr.getAddress() instanceof Inet4Address) || !addr.getAddress().isSiteLocalAddress()) {
                        // Skip non-site-local or non-IPv4 addresses
                        continue;
                    }

                    byte[] targetAddrBytes = targetAddress.getAddress();
                    byte[] ifaceAddrBytes = addr.getAddress().getAddress();

                    // Compare prefix to ensure it's the same
                    boolean addressMatches = true;
                    for (int i = 0; i < addr.getNetworkPrefixLength(); i++) {
                        if ((ifaceAddrBytes[i / 8] & (1 << (i % 8))) != (targetAddrBytes[i / 8] & (1 << (i % 8)))) {
                            addressMatches = false;
                            break;
                        }
                    }

                    if (addressMatches) {
                        return false;
                    }
                }
            }

            // Couldn't find a matching interface
            return true;
        } catch (Exception e) {
            // Catch all exceptions because some broken Android devices
            // will throw an NPE from inside getNetworkInterfaces().
            e.printStackTrace();
            return false;
        }
    }

    private Uri parseRawUserInputToUri(String rawUserInput) {
        // Try adding a scheme and parsing the remaining input.
        // This handles input like 127.0.0.1:47989, [::1], [::1]:47989, and 127.0.0.1.
        Uri uri = Uri.parse("art://" + rawUserInput);
        if (uri.getHost() != null && !uri.getHost().isEmpty()) {
            return uri;
        }

        // Attempt to escape the input as an IPv6 literal.
        // This handles input like ::1.
        uri = Uri.parse("art://[" + rawUserInput + "]");
        if (uri.getHost() != null && !uri.getHost().isEmpty()) {
            return uri;
        }

        return null;
    }

    private void doAddPc(String rawUserInput) throws InterruptedException {
        boolean wrongSiteLocal = false;
        boolean invalidInput = false;
        boolean success;
        int portTestResult;

        model.setBusy(true);

        Uri uri = parseRawUserInputToUri(rawUserInput);
        try {
            ComputerDetails details = new ComputerDetails();

            // Check if we parsed a host address successfully
            if (uri != null && uri.getHost() != null && !uri.getHost().isEmpty()) {
                String host = uri.getHost();
                int port = uri.getPort();

                // If a port was not specified, use the default
                if (port == -1) {
                    port = NvHTTP.DEFAULT_HTTP_PORT;
                }

                // A Tailscale address goes in its own slot, tried last, so it doesn't
                // replace the DDNS (or other) address typed before
                if (com.limelight.utils.VpnAddress.isTailscale(host)) {
                    details.vpnAddress = new ComputerDetails.AddressTuple(host, port);
                } else {
                    details.manualAddress = new ComputerDetails.AddressTuple(host, port);
                }
                success = managerBinder.addComputerBlocking(details);
                if (!success){
                    wrongSiteLocal = isWrongSubnetSiteLocalAddress(host);
                }
            } else {
                // Invalid user input
                success = false;
                invalidInput = true;
            }
        } catch (InterruptedException e) {
            // Propagate the InterruptedException to the caller for proper handling
            model.setBusy(false);
            throw e;
        } catch (IllegalArgumentException e) {
            // This can be thrown from OkHttp if the host fails to canonicalize to a valid name.
            // https://github.com/square/okhttp/blob/okhttp_27/okhttp/src/main/java/com/squareup/okhttp/HttpUrl.java#L705
            e.printStackTrace();
            success = false;
            invalidInput = true;
        }

        // Keep the SpinnerDialog open while testing connectivity
        if (!success && !wrongSiteLocal && !invalidInput) {
            // Run the test before dismissing the spinner because it can take a few seconds.
            portTestResult = MoonBridge.testClientConnectivity(ServerHelper.CONNECTION_TEST_SERVER, 443,
                    MoonBridge.ML_PORT_FLAG_TCP_47984 | MoonBridge.ML_PORT_FLAG_TCP_47989);
        } else {
            // Don't bother with the test if we succeeded or the IP address was bogus
            portTestResult = MoonBridge.ML_TEST_RESULT_INCONCLUSIVE;
        }

        model.setBusy(false);
        if (cancelled) {
            return;
        }

        if (invalidInput) {
            Dialog.displayDialog(activity, activity.getString(R.string.conn_error_title), activity.getString(R.string.addpc_unknown_host), false);
        }
        else if (wrongSiteLocal) {
            Dialog.displayDialog(activity, activity.getString(R.string.conn_error_title), activity.getString(R.string.addpc_wrong_sitelocal), false);
        }
        else if (!success) {
            String dialogText;
            if (portTestResult != MoonBridge.ML_TEST_RESULT_INCONCLUSIVE && portTestResult != 0)  {
                dialogText = activity.getString(R.string.nettest_text_blocked);
            }
            else {
                dialogText = activity.getString(R.string.addpc_fail);
            }
            Dialog.displayDialog(activity, activity.getString(R.string.conn_error_title), dialogText, false);
        }
        else {
            activity.runOnUiThread(() -> {
                Notice.done(activity, R.string.addpc_success);
                close.run();
                // Its work is done. Stopped in the meantime, there is none any more
                if (addThread != null) {
                    addThread.interrupt();
                }

                String pin = uri.getQueryParameter("pin");
                String passphrase = uri.getQueryParameter("passphrase");
                if (pin != null && passphrase != null) {
                    Intent intent = new Intent(activity, PcView.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
                    intent.putExtra("hostname", uri.getHost());
                    intent.putExtra("port", uri.getPort());
                    intent.putExtra("pin", pin);
                    intent.putExtra("passphrase", passphrase);

                    activity.startActivity(intent);
                }
            });
        }
    }

    /** Adds what waits, and all that is still to come. */
    public void start(ComputerManagerService.ComputerManagerBinder binder) {
        if (addThread != null || cancelled) {
            return;
        }
        managerBinder = binder;
        addThread = new Thread() {
            @Override
            public void run() {
                while (!isInterrupted()) {
                    try {
                        String computer = computersToAdd.take();
                        doAddPc(computer);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        };
        addThread.setName("UI - PcAdder");
        addThread.start();
    }

    /** Waits for its end: call it before the service goes. */
    public void stop() {
        if (addThread != null) {
            addThread.interrupt();

            try {
                addThread.join();
            } catch (InterruptedException e) {
                e.printStackTrace();

                // InterruptedException clears the thread's interrupt status. Since we can't
                // handle that here, we will re-interrupt the thread to set the interrupt
                // status back to true.
                Thread.currentThread().interrupt();
            }

            addThread = null;
        }
    }

    @Override
    public void cancel() {
        cancelled = true;
        if (addThread != null) {
            addThread.interrupt();
        }
        close.run();
    }

    /**
     * For a link that brings a pin and a passphrase along: it may be anyone's, so {@link #accept} comes first.
     * @param address with all the link has
     * @param name what to call the PC
     */
    public void ask(String address, String name) {
        asked = address;
        model.setAsks(name);
    }

    @Override
    public void accept() {
        if (model.getAsks() == null || cancelled) {
            return;
        }
        model.setAsks(null);
        model.setBusy(true);
        computersToAdd.add(asked);
    }

    @Override
    public void submit() {
        if (model.getBusy() || cancelled) {
            return;
        }
        String hostAddress = model.getHost().trim();

        if (hostAddress.length() == 0) {
            model.setWrong(R.string.addpc_enter_ip);
            return;
        }

        model.setBusy(true);
        computersToAdd.add(hostAddress);
    }
}
