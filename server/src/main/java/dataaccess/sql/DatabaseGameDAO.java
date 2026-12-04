package dataaccess.sql;

import chess.ChessGame;
import com.google.gson.Gson;
import dataaccess.DataAccessException;
import dataaccess.GameDAO;
import model.GameData;
import model.GameListData;
import model.RequestCreateGame;
import model.RequestJoinGame;

import javax.xml.crypto.Data;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;

public class DatabaseGameDAO implements GameDAO {

    private int counter = 1;

    public DatabaseGameDAO() throws DataAccessException {
        try (Connection conn = DatabaseManager.getConnection()) {
            String configStatement = """
                    CREATE TABLE IF NOT EXISTS games (
                      `id` int NOT NULL AUTO_INCREMENT,
                      `gameID` int NOT NULL,
                      `whiteUsername` varchar(256) NULL,
                      `blackUsername` varchar(256) NULL,
                      `gameName` varchar(256) NOT NULL,
                      `GameData` TEXT NOT NULL,
                      PRIMARY KEY (`id`),
                      INDEX(gameID)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
                    """;
            try (var preparedStatement = conn.prepareStatement(configStatement)) {
                preparedStatement.executeUpdate();
            }
        } catch (SQLException ex) {
            throw new DataAccessException("the server experienced an internal error");
        }
    }

    @Override
    public int createGame(RequestCreateGame gameRequest) throws DataAccessException {
        String authToken = gameRequest.authToken();
        String gameName = gameRequest.gameName();
        String whiteUserName = gameRequest.whiteUserName();
        String blackUserName = gameRequest.blackUserName();

        if ((authToken == null) || (gameName == null)) {
            throw new DataAccessException("bad request");
        }

        var game = new Gson().toJson(new ChessGame());

        try (Connection conn = DatabaseManager.getConnection()) {
            var preparedStatement = conn.prepareStatement("INSERT INTO games (gameID, whiteUsername, blackUsername, " +
                    "gameName, GameData) VALUES (?, ?, ?, ?, ?)");
            preparedStatement.setInt(1, counter);
            preparedStatement.setString(2, whiteUserName);
            preparedStatement.setString(3, blackUserName);
            preparedStatement.setString(4, gameName);
            preparedStatement.setString(5, game);
            preparedStatement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("the server experienced an internal error");
        }
        return counter++;
    }

    @Override
    public GameListData listGames(String authToken) throws DataAccessException {
        try (Connection conn = DatabaseManager.getConnection()) {
            var preparedStatement = conn.prepareStatement("SELECT * FROM games");
            var result = preparedStatement.executeQuery();
            var gameList = new HashSet<GameData>();
            boolean flag = false;
            while (result.next()) {
                int gameID = result.getInt("gameID");
                String whiteUsername = result.getString("whiteUsername");
                String blackUsername = result.getString("blackUsername");
                String gameName = result.getString("gameName");

                ChessGame chessGame = new Gson().fromJson(result.getString("GameData"), ChessGame.class);

                GameData game = new GameData(
                        gameID,
                        whiteUsername,
                        blackUsername,
                        gameName,
                        chessGame
                );

                gameList.add(game);
                flag = true;
            }
            if (flag) {
                return new GameListData(gameList);
            }
            return new GameListData(new HashSet<>());
        } catch (SQLException error) {
            throw new DataAccessException("the server experienced an internal error");
        }
    }

    @Override
    public void joinGame(RequestJoinGame joinRequest, String username) throws DataAccessException {
        int gameID = joinRequest.gameID();
        String playerColor = joinRequest.playerColor();

        if ((gameID < 1) || (playerColor == null)) {
            throw new DataAccessException("bad request");
        }

        try (Connection conn = DatabaseManager.getConnection()) {
            var preparedStatement = conn.prepareStatement("SELECT * FROM games WHERE gameID = ?");
            preparedStatement.setInt(1, gameID);
            var result = preparedStatement.executeQuery();
            if (result.next()) {
                var whiteUsername = result.getString("whiteUsername");
                var blackUsername = result.getString("blackUsername");
                var gameName = result.getString("gameName");
                var chessGame = new Gson().fromJson(result.getString("GameData"), ChessGame.class);
                GameData game = new GameData(gameID, whiteUsername, blackUsername, gameName, chessGame);
                switch (playerColor) {
                    case "WHITE":
                        if (game.whiteUsername() != null) {
                            if (game.whiteUsername().equals(username)) {
                                break;
                            }
                            throw new DataAccessException("already taken");
                        }
                        preparedStatement = conn.prepareStatement("UPDATE games SET whiteUsername = ? WHERE gameID = ?");
                        preparedStatement.setString(1, username);
                        preparedStatement.setInt(2, gameID);
                        preparedStatement.executeUpdate();
                        return;
                    case "BLACK":
                        if (game.blackUsername() != null) {
                            if (game.blackUsername().equals(username)) {
                                break;
                            }
                            throw new DataAccessException("already taken");
                        }
                        preparedStatement = conn.prepareStatement("UPDATE games SET blackUsername = ? WHERE gameID = ?");
                        preparedStatement.setString(1, username);
                        preparedStatement.setInt(2, gameID);
                        preparedStatement.executeUpdate();
                        return;
                    default:
                        throw new DataAccessException("bad request");
                }
            } else {
                throw new DataAccessException("bad request");
            }
        } catch (SQLException error) {
            throw new DataAccessException("the server experienced an internal error");
        }
    }

    @Override
    public void updateGame(GameData game, int gameID) throws DataAccessException {
        try (Connection conn = DatabaseManager.getConnection()) {
            var preparedStatement = conn.prepareStatement("UPDATE games SET GameData = ? WHERE gameID = ?");
            preparedStatement.setString(1, new Gson().toJson(game.game()));
            preparedStatement.setInt(2, gameID);
            preparedStatement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("the server experienced an internal error");
        }
    }

    @Override
    public void leaveGame(String authToken, GameData game, int gameID,
                          ChessGame.TeamColor teamColor) throws DataAccessException {
        if (game == null || game.gameID() != gameID || teamColor == null) {
            throw new DataAccessException("bad request");
        }

        boolean isWhite = teamColor == ChessGame.TeamColor.WHITE;
        String column = isWhite ? "whiteUsername" : "blackUsername";
        String seatedUsername = isWhite ? game.whiteUsername() : game.blackUsername();

        if (seatedUsername == null) {
            return;
        }

        String sql = "UPDATE games SET " + column + " = NULL"
                + " WHERE gameID = ? AND " + column + " = ?";

        try (Connection conn = DatabaseManager.getConnection();
             var statement = conn.prepareStatement(sql)) {
            statement.setInt(1, gameID);
            statement.setString(2, seatedUsername);
            statement.executeUpdate();
        } catch (SQLException ex) {
            throw new DataAccessException("Failed to clear the player's seat", ex);
        }
    }

    @Override
    public void clear() throws DataAccessException {
        try (Connection conn = DatabaseManager.getConnection()) {
            var preparedStatement = conn.prepareStatement("TRUNCATE TABLE games");
            preparedStatement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("the server failed to clear the database");
        }
    }
}
