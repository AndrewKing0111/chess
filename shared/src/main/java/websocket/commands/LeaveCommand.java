package websocket.commands;

import chess.ChessGame;

public class LeaveCommand extends UserGameCommand {

    private ChessGame.TeamColor teamColor;
    private boolean observing;

    public LeaveCommand(CommandType commandType, String authToken, Integer gameID, ChessGame.TeamColor teamColor, boolean observer) {
        super(commandType, authToken, gameID);
        this.teamColor = teamColor;
        this.observing = observer;
    }

    public ChessGame.TeamColor getTeamColor() {
        return teamColor;
    }

    public boolean isObserving() {
        return observing;
    }
}
