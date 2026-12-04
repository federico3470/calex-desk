package ar.calex.desk;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Android solo deja ver la música a quien tiene «acceso a notificaciones». Las notificaciones solo se miran si las activás en Ajustes.
 * Además el sistema lo mantiene encendido, así el otro celular puede conectarse aunque la app esté cerrada.
 */
public class Oido extends NotificationListenerService {
    @Override public void onListenerConnected() { Central.de(this).despertar(); }
    @Override public void onNotificationPosted(StatusBarNotification s) { Avisos.llego(this, s); }
}
