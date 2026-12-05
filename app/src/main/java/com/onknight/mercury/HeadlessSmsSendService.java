package com.onknight.mercury;

import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.IBinder;
import android.telephony.TelephonyManager;

/** Handles "respond via message" quick replies from the dialer's incoming-call screen. */
public class HeadlessSmsSendService extends Service {

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && TelephonyManager.ACTION_RESPOND_VIA_MESSAGE.equals(intent.getAction())) {
            Uri data = intent.getData();
            String body = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (data != null && body != null && !body.isEmpty()) {
                String ssp = data.getSchemeSpecificPart();
                int q = ssp.indexOf('?');
                if (q >= 0) ssp = ssp.substring(0, q);
                for (String to : Uri.decode(ssp).split("[,;]")) {
                    String number = to.trim();
                    if (number.isEmpty()) continue;
                    try {
                        SmsSender.send(this, number, body);
                    } catch (Exception ignored) {
                        // SEND_SMS missing or invalid number
                    }
                }
            }
        }
        stopSelf(startId);
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
