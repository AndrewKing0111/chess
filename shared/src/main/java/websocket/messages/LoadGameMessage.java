package websocket.messages;

import model.GameData;

public class LoadGameMessage extends ServerMessage {
    private GameData game;
    private int gameID;

    public LoadGameMessage(ServerMessageType type, GameData game, String authToken) {
        super(type);
        this.game = game;
        this.gameID = game.gameID();
    }

    public GameData getGame() {
        return this.game;
    }

    public int getGameID() { return gameID; }
}
