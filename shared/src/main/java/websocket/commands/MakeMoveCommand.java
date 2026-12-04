package websocket.commands;

import chess.ChessGame;
import chess.ChessMove;

public class MakeMoveCommand extends UserGameCommand {

    private final ChessMove move;
    private final ChessGame.TeamColor teamColor;

    public MakeMoveCommand(CommandType commandType, String authToken, Integer gameID, ChessMove move, ChessGame.TeamColor teamColor) {
        super(commandType, authToken, gameID);
        this.move = move;
        this.teamColor = teamColor;
    }

    public ChessMove getMove() {
        return move;
    }

    public ChessGame.TeamColor getTeamColor() {
        return teamColor;
    }
}
