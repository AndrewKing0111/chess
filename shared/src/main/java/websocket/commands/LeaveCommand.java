package websocket.commands;

import chess.ChessGame;

public class LeaveCommand extends UserGameCommand {

    private ChessGame.TeamColor teamColor;

    public LeaveCommand(CommandType commandType, String authToken, Integer gameID, ChessGame.TeamColor teamColor) {
        super(commandType, authToken, gameID);
        this.teamColor = teamColor;
    }

    public ChessGame.TeamColor getTeamColor() {
        return teamColor;
    }
}
