package websocket.messages;

import model.GameData;

public class LoadGameMessage extends ServerMessage {
    private final GameData game;
    private final String authToken;
    private final int gameID;

    public LoadGameMessage(ServerMessageType type, GameData game, String authToken) {
        super(type);
        this.game = game;
        this.gameID = game.gameID();
        this.authToken = authToken;
    }

    public GameData getGame() {
        return this.game;
    }

    public int getGameID() { return gameID; }

    public String getAuthToken() { return authToken; }
}
