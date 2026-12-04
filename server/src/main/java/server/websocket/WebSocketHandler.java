package server.websocket;

import chess.ChessGame;
import chess.ChessPosition;
import chess.InvalidMoveException;
import com.google.gson.Gson;
import dataaccess.DataAccessException;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsCloseHandler;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsConnectHandler;
import io.javalin.websocket.WsMessageContext;
import io.javalin.websocket.WsMessageHandler;
import model.GameData;
import service.Service;
import websocket.commands.LeaveCommand;
import websocket.commands.MakeMoveCommand;
import websocket.commands.ResignCommand;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import static chess.ChessGame.TeamColor.*;

public class WebSocketHandler implements WsConnectHandler, WsMessageHandler, WsCloseHandler {

    private final ConnectionManager connections;
    private final Service service;

    public WebSocketHandler(ConnectionManager connections, Service service) {
        this.connections = connections;
        this.service = service;
    }

    @Override
    public void handleConnect(WsConnectContext ctx) {
        System.out.println("Websocket connected");
        ctx.enableAutomaticPings();
    }

    @Override
    public void handleMessage(WsMessageContext ctx) throws DataAccessException {
        var connection = new SessionConnection(ctx.session);
        try {
            var command = new Gson().fromJson(ctx.message(), UserGameCommand.class);
            switch (command.getCommandType()) {
                case CONNECT:
                    connect(connection, command);
                    connections.sendTo(connection, new LoadGameMessage(ServerMessage.ServerMessageType.LOAD_GAME,
                            service.getGame(command.getAuthToken(), command.getGameID())));
                    break;
                case MAKE_MOVE:
                    makeMove(connection, new Gson().fromJson(ctx.message(), MakeMoveCommand.class));
                    break;
                case LEAVE:
                    leave(connection, new Gson().fromJson(ctx.message(), LeaveCommand.class));
                    break;
                case RESIGN:
                    resign(connection, new Gson().fromJson(ctx.message(), ResignCommand.class));
                    break;
            }
        } catch (Exception ex) {
            throw new DataAccessException("the server experienced an internal error");
        }
    }

    private void connect(SessionConnection connection, UserGameCommand command) throws DataAccessException {
        Integer gameID = command.getGameID();
        if (gameID == null) {
            throw new DataAccessException("Missing game ID");
        }

        String authToken = command.getAuthToken();
        GameData gameData = null;
        try {
            gameData = service.getGame(authToken, gameID);
            if (gameData == null) {
                connections.sendTo(connection, new ErrorMessage("Game not found."));
                return;
            }
        } catch (DataAccessException ex) {
            connections.sendTo(connection, new ErrorMessage("Bad authorization."));
            return;
        }

        String username = service.getUsername(authToken);
        String role = "an observer";
        if (username.equals(gameData.whiteUsername())) {
            role = "WHITE";
        } else if (username.equals(gameData.blackUsername())) {
            role = "BLACK";
        }

        connections.add(connection, gameID, username);
        connections.broadcastToGame(gameID, connection, new NotificationMessage(
                ServerMessage.ServerMessageType.NOTIFICATION,
                username + " joined the game as " + role + "."));
    }

    private synchronized void makeMove(SessionConnection connection, MakeMoveCommand command) throws DataAccessException {
        Integer gameID = command.getGameID();

        String authToken = command.getAuthToken();
        GameData gameData = null;
        try {
            gameData = service.getGame(authToken, gameID);
            if (gameData == null) {
                connections.sendTo(connection, new ErrorMessage("Game not found."));
                return;
            }
            if (gameData.game().isGameOver()) {
                connections.sendTo(connection, new ErrorMessage("Error: The game is over."));
                return;
            }
        } catch (DataAccessException ex) {
            connections.sendTo(connection, new ErrorMessage("Bad authorization."));
            return;
        }

        String username = service.getUsername(authToken);
        try {
            ChessGame.TeamColor currentTurn = gameData.game().getTeamTurn();
            if ((currentTurn == WHITE && gameData.whiteUsername().equals(username)) ||
                    (currentTurn == BLACK && gameData.blackUsername().equals(username))){
                ChessPosition start = command.getMove().getStartPosition();
                char startLetter = getLetter(start.getColumn());
                ChessPosition end = command.getMove().getEndPosition();
                char endLetter = getLetter(end.getColumn());

                var startPiece = gameData.game().getBoard().getPiece(start);
                if (startPiece == null) {
                    connections.sendTo(connection, new ErrorMessage(
                            "Error: No piece on " + startLetter + start.getRow() + "."));
                    return;
                }
                if (startPiece.getTeamColor() != currentTurn) {
                    connections.sendTo(connection, new ErrorMessage("You tried to move an opponent's piece."));
                    return;
                }
                var pieceType = startPiece.getPieceType();
                var capturedPiece = gameData.game().getBoard().getPiece(end);
                try {
                    gameData.game().makeMove(command.getMove());
                    var nextTurn = gameData.game().getTeamTurn();
                    boolean inCheck = gameData.game().isInCheck(nextTurn);
                    boolean checkmate = inCheck && gameData.game().isInCheckmate(nextTurn);
                    boolean stalemate = !inCheck && gameData.game().isInStalemate(nextTurn);

                    if (checkmate) {
                        gameData.game().endGame();
                        connections.broadcastToGame(gameID, null, new NotificationMessage(
                                ServerMessage.ServerMessageType.NOTIFICATION, "Checkmate! " + username +
                                " has won the game!"));
                    } else if (stalemate) {
                        connections.broadcastToGame(gameID, null, new NotificationMessage(
                                ServerMessage.ServerMessageType.NOTIFICATION, "Stalemate! The game is over."));
                    }

                    service.updateGame(authToken, gameData);

                    connections.broadcastToGame(gameID, connection, new NotificationMessage(
                            ServerMessage.ServerMessageType.NOTIFICATION, username + " moved " + pieceType +
                            " from " + startLetter + start.getRow() + " to " + endLetter + end.getRow() + ","));


                    if (capturedPiece != null) {
                        String opponentUsername = currentTurn == WHITE
                                ? gameData.blackUsername()
                                : gameData.whiteUsername();

                        connections.broadcastToGame(gameID, null, new NotificationMessage(
                                ServerMessage.ServerMessageType.NOTIFICATION,
                                username + "'s " + pieceType + " took " + opponentUsername + "'s " +
                                        capturedPiece.getPieceType()));
                    }
                } catch (DataAccessException ex) {
                    connections.sendTo(connection, new ErrorMessage("Invalid move."));
                }

                connections.broadcastToGame(gameID, null, new LoadGameMessage(ServerMessage.ServerMessageType.LOAD_GAME, gameData));
            } else {
                connections.sendTo(connection, new ErrorMessage("Not your turn."));
            }
        } catch (InvalidMoveException ex) {
            connections.sendTo(connection, new ErrorMessage("Invalid move."));
        }
    }

    private char getLetter(int n) {
        return (char)(n - 1 + 'a');
    }

    private void leave(Connection connection, LeaveCommand command)
            throws DataAccessException{
        String username = service.getUsername(command.getAuthToken());
        var authToken = command.getAuthToken();
        var gameData = service.getGame(authToken, command.getGameID());
        if (!command.isObserving()) {
            if (username.equals(gameData.whiteUsername())) {
                service.leaveGame(authToken, gameData, WHITE);
            } else if (username.equals(gameData.blackUsername())) {
                service.leaveGame(authToken, gameData, BLACK);
            }
        }
        removeAndNotify(connection, " left the game.");
    }

    private synchronized void resign(Connection connection, ResignCommand command) {
        if (command.isObserving()) {
            connections.sendTo(connection, new ErrorMessage("You are an observer, you cannot resign."));
        }

        var membership = connections.getMembership(connection);
        Integer gameID = command.getGameID();

        if (membership == null || gameID == null || gameID != membership.gameID()) {
            connections.sendTo(connection, new ErrorMessage("Error: You are not in this game."));
            return;
        }

        String token = command.getAuthToken();

        try {
            var gameData = service.getGame(token, gameID);
            if (gameData == null) {
                connections.sendTo(connection, new ErrorMessage("Error: Game not found."));
                return;
            }

            String username = service.getUsername(token);
            boolean seated = username.equals(gameData.whiteUsername()) || username.equals(gameData.blackUsername());

            if (!username.equals(membership.username()) || !seated) {
                connections.sendTo(connection, new ErrorMessage("Error: Only a player in this game can resign."));
                return;
            }

            if (gameData.game().isGameOver()) {
                connections.sendTo(connection, new ErrorMessage("Error: The game is already over."));
                return;
            }

            gameData.game().endGame();
            service.updateGame(token, gameData);

            connections.broadcastToGame(gameID, null, new NotificationMessage(
                    ServerMessage.ServerMessageType.NOTIFICATION,
                    username + " resigned. The game is over."));
        } catch (DataAccessException ex) {
            connections.sendTo(connection, new ErrorMessage("Error: Could not resign."));
        }
    }

    @Override
    public void handleClose(WsCloseContext ctx) {
        removeAndNotify(new SessionConnection(ctx.session), " disconnected.");
    }

    private void removeAndNotify(Connection connection, String suffix) {
        var membership = connections.remove(connection);
        if (membership == null) {
            return;
        }

        connections.broadcastToGame(membership.gameID(), connection, new NotificationMessage(
                ServerMessage.ServerMessageType.NOTIFICATION, membership.username() + suffix));
    }
}