package websocket.messages;

import model.GameData;

import java.util.Objects;


public class Load_GameServerMessage {
    public GameData game;
    private final String authToken;
    private final int gameID;
    private final ServerMessageType serverMessageType;

    public enum ServerMessageType {
        LOAD_GAME,
        ERROR,
        NOTIFICATION
    }

    public Load_GameServerMessage(ServerMessageType type, String authToken, int gameID) {
        this.serverMessageType = type;
        this.gameID = gameID;
        this.authToken = authToken;
    }

    public ServerMessageType getServerMessageType() {
        return this.serverMessageType;
    }

    public String getAuthToken() {
        return this.authToken;
    }

    public int getGameID() {
        return this.gameID;
    }

    public GameData getGame() {
        return this.game;
    }

    public void setGame(GameData game) {
        this.game = game;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Load_GameServerMessage that)) {
            return false;
        }
        return getServerMessageType() == that.getServerMessageType();
    }

    @Override
    public int hashCode() {
        return Objects.hash(getServerMessageType());
    }
}
