package app.tripsplitter;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.IBinder;

public class TrackService extends Service implements LocationListener {
    private Location last;
    private LocationManager lm;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("track", 0); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        Notification.Builder b;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            try {
                Class<?> ch = Class.forName("android.app.NotificationChannel");
                Object channel = ch.getConstructor(String.class, CharSequence.class, int.class).newInstance("track", "Trip tracking", 2);
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                nm.getClass().getMethod("createNotificationChannel", ch).invoke(nm, channel);
                b = Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(this, "track");
            } catch (Exception e) { b = new Notification.Builder(this); }
        } else b = new Notification.Builder(this);
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), 0x04000000 /* FLAG_IMMUTABLE */);
        b.setContentTitle("Tracking trip distance").setContentText(prefs(this).getString("name", "Trip splitter"))
         .setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentIntent(pi).setOngoing(true);
        startForeground(7, b.build());
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 20000, 50, this);
        } catch (SecurityException e) { stopSelf(); }
        catch (Exception e) {}
        try { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 60000, 200, this); } catch (Exception e) {}
        return START_STICKY;
    }

    @Override
    public void onLocationChanged(Location l) {
        if (l.getAccuracy() > 100) return;
        if (last != null) {
            float d = last.distanceTo(l);
            if (d < 50) return;
            SharedPreferences p = prefs(this);
            p.edit().putFloat("km", p.getFloat("km", 0) + d / 1000f).apply();
        }
        last = l;
    }

    @Override public void onDestroy() { if (lm != null) try { lm.removeUpdates(this); } catch (Exception e) {} super.onDestroy(); }
    @Override public void onStatusChanged(String s, int i, Bundle b) {}
    @Override public void onProviderEnabled(String s) {}
    @Override public void onProviderDisabled(String s) {}
}
