package client.websocket;

import javax.management.Notification;

public interface NotificationObserver {
    void notify(Notification notification);
}
