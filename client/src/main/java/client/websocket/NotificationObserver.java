package client.websocket;

import websocket.messages.NotificationMessage;

public interface NotificationObserver {
    void notify(NotificationMessage notification);
}
