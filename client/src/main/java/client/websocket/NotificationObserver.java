package client.websocket;

import model.GameData;
import websocket.messages.NotificationMessage;

public interface NotificationObserver {
    void notify(NotificationMessage notification);

    void loadGame(GameData game);

    void showError(String errorMessage);
}
