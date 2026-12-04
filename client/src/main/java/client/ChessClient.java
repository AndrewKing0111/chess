package client;

import chess.*;
import client.websocket.NotificationObserver;
import client.websocket.WebSocketFacade;
import model.GameData;
import websocket.messages.NotificationMessage;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static chess.ChessGame.TeamColor.*;
import static client.State.*;
import static ui.EscapeSequences.*;

public class ChessClient implements NotificationObserver{
    private final ServerFacade serverFacade;
    private State state = LOGGED_OUT;
    private WebSocketFacade ws;
    private ChessGame.TeamColor currentTeamColor;
    private GameData currentGame;
    private ArrayList<String> authTokens = new ArrayList<>();
    private final Object consoleLock = new Object();
    private boolean promptVisible;
    private boolean observing = false;

    public ChessClient() {
        try {
            waitForServer();
        } catch (Exception ex) {
            printException(ex);
        }

        try {
            serverFacade = new ServerFacade("http://localhost:8080");
            ws = new WebSocketFacade("http://localhost:8080", this);
        } catch (Exception ex) {
            printException(ex);
        }

        var scanner = new Scanner(System.in);
        String userInput;

        System.out.printf("%s Welcome to 240 Chess! %s\nType 'help' in any screen for helo with available commands.\n",
                WHITE_KING, BLACK_KING);
        while (true) {
            synchronized (consoleLock) {
                renderPrompt();
                promptVisible = true;
            }

            userInput = scanner.nextLine();

            synchronized (consoleLock) {
                promptVisible = false;
            }
            String[] userInputParts = userInput.split(" ");

            switch (state) {
                case LOGGED_OUT:
                    loggedOutMenu(userInputParts);
                    break;
                case LOGGED_IN:
                    loggedInMenu(userInputParts);
                    break;
                case IN_GAME:
                    if (observing) {
                        observerInGameMenu(userInputParts);
                    } else {
                        playerInGameMenu(userInputParts);
                    }
                    break;
            }
        }
    }

    private int getNumber(char c) {
        return c - 'a' + 1;
    }

    private void loggedOutMenu(String[] parts) {
        try {
            switch (parts[0]) {
                case "clear":
                    serverFacade.clear();
                    break;
                case "help":
                    System.out.println("help - with possible commands");
                    System.out.println("login <USERNAME> <PASSWORD> - to play chess");
                    System.out.println("quit - playing chess");
                    System.out.println("register <USERNAME> <PASSWORD> <EMAIL> - to create an account");
                    break;
                case "login":
                    var result = serverFacade.loginUser(parts[1], parts[2]);
                    authTokens.add(result.authToken());
                    state = LOGGED_IN;
                    System.out.printf("Logged in as %s\n", result.username());
                    break;
                case "register":
                    result = serverFacade.registerUser(parts[1], parts[2], parts[3]);
                    authTokens.add(result.authToken());
                    state = LOGGED_IN;
                    System.out.printf("Logged in as %s\n", result.username());
                    break;
                case "quit":
                    System.out.println("Thanks for playing!");
                    System.exit(0);
                default:
                    System.out.println("Invalid input. Please try again.");
            }
        } catch (Exception ex) {
            printException(ex);
        }
    }

    private void loggedInMenu(String[] parts) {
        try {
            switch (parts[0]) {
                case "clear":
                    serverFacade.clear();
                    break;
                case "create":
                    serverFacade.createGame(parts[1], authTokens.getFirst());
                    break;
                case "help":
                    System.out.println("create <NAME> - a game");
                    System.out.println("help - with possible commands");
                    System.out.println("join [WHITE|BLACK] <ID> - a game");
                    System.out.println("list - games");
                    System.out.println("logout - when you are done");
                    System.out.println("observe <ID> - a game");
                    System.out.println("quit - playing chess");
                    break;
                case "join":
                    observing = false;
                    var gameData = getGame(Integer.parseInt(parts[2]));

                    if (gameData == null) {
                        throw new ResponseException(ResponseException.Code.ClientError, "Game not found!");
                    }

                    serverFacade.joinGame(parts[1], String.valueOf(gameData.gameID()), authTokens.getFirst());

                    if (parts[1].equals("WHITE")) {
                        currentTeamColor = WHITE;
                    } else {
                        currentTeamColor = BLACK;
                    }

                    state = IN_GAME;
                    currentGame = gameData;
                    ws.connect(authTokens.getFirst(), gameData.gameID());

                    break;
                case "list":
                    var gameList = getGameList();
                    if (gameList.isEmpty()) {
                        System.out.println("No games created!");
                    } else {
                        System.out.println("Game Number  Game Name  White Player  Black Player");
                        int num = 1;
                        for (var game : gameList) {
                            System.out.printf("%11s  %9s  %12s  %12s\n", num++, game.gameName(),
                                    (game.whiteUsername() == null) ? "none" : game.whiteUsername(),
                                    (game.blackUsername() == null) ? "none" : game.blackUsername());
                        }
                    }
                    break;
                case "logout":
                    serverFacade.logoutUser(authTokens.getLast());
                    state = LOGGED_OUT;
                    break;
                case "observe":
                    var watchedGame = getGame(Integer.parseInt(parts[1]));
                    if (watchedGame == null) {
                        throw new ResponseException(
                                ResponseException.Code.ClientError, "Game not found!");
                    }

                    observing = true;
                    currentTeamColor = WHITE;  // Board perspective
                    currentGame = watchedGame;
                    state = IN_GAME;
                    ws.connect(authTokens.getFirst(), watchedGame.gameID());
                    break;
                case "quit":
                    System.out.println("Thanks for playing!");
                    System.exit(0);
                    break;
                default:
                    System.out.println("Invalid input. Please try again.");
            }
        } catch (Exception ex) {
            printException(ex);
        }
    }

    private void playerInGameMenu(String[] parts) {
        try {
            switch (parts[0]) {
                case "help":
                    System.out.println("help - with possible commands");
                    System.out.println("highlight <COLUMN> <ROW> - highlight all possible moves that the specified" +
                            "chess piece can make.");
                    System.out.println("leave - exits the game you are currently playing without ending it.");
                    System.out.println("move <START_COLUMNSTART_ROW> <END_COLUMNEND_ROW> - tell the game what" +
                            "move you would like to make. Ex: If I want to move my bishop from c1 to f4, I would " +
                            "enter \"move c1 f4\"");
                    System.out.println("redraw - redraws the chess board (can help if board fails to update).");
                    System.out.println("resign - you will receive a confirmation prompt. If confirmed, you will" +
                            "forfeit the game. You will not automatically leave the game.");
                    break;
                case "highlight":
                    String square = parts[1];
                    var start = new ChessPosition(
                            square.charAt(1) - '0',
                            getNumber(Character.toLowerCase(square.charAt(0))));

                    synchronized (consoleLock) {
                        var moves = currentGame.game().validMoves(start);
                        if (moves == null) {
                            System.out.println("No piece on " + square + ".");
                            break;
                        }

                        Set<ChessPosition> highlights = new HashSet<>();
                        highlights.add(start);
                        for (var move : moves) {
                            highlights.add(move.getEndPosition());
                        }

                        renderBoard(currentGame, currentTeamColor, highlights);
                    }
                    break;
                case "leave":
                    state = LOGGED_IN;
                    ws.playerLeave(authTokens.getFirst(), currentGame.gameID());
                    currentGame = null;
                    observing = false;
                    break;
                case "move":
                    String[] loc1 = parts[1].split("");
                    String[] loc2 = parts[2].split("");
                    var move = new ChessMove(
                            new ChessPosition(Integer.parseInt(loc1[1]), getNumber(loc1[0].charAt(0))),
                            new ChessPosition(Integer.parseInt(loc2[1]), getNumber(loc2[0].charAt(0))),
                            null);
                    ws.makeMove(authTokens.getFirst(), currentGame.gameID(), move);
                    break;
                case "redraw":
                    var gameList = serverFacade.listGames(authTokens.getFirst());
                    for (var game : gameList.games()) {
                        if (game.gameID() == currentGame.gameID()) {
                            renderBoard(currentGame, currentTeamColor, null);
                        }
                    }
                    break;
                case "resign":
                    System.out.println("Are you sure you want to forfeit the game? (y/n)");
                    Scanner scanner = new Scanner(System.in);
                    String userInput = scanner.nextLine();

                    switch (userInput) {
                        case "y":
                            break;
                        case "n":
                            break;
                        default:
                            System.out.println("Invalid input. Please try again.");
                    }
                default:
                    System.out.println("Invalid input. Please try again.");
            }
        } catch (Exception ex) {
            printException(ex);
        }
    }

    private void observerInGameMenu(String[] parts) {
        try {
            switch (parts[0]) {
                case "help":
                    System.out.println("help - with possible commands");
                    System.out.println("highlight <COLUMN> <ROW> - highlight all possible moves that the specified" +
                            "chess piece can make.");
                    System.out.println("leave - exits the game you are currently playing without ending it.");
                    System.out.println("redraw - redraws the chess board (can help if board fails to update).");
                    break;
                case "highlight":
                    String square = parts[1];
                    var start = new ChessPosition(
                            square.charAt(1) - '0',
                            getNumber(Character.toLowerCase(square.charAt(0))));

                    synchronized (consoleLock) {
                        var moves = currentGame.game().validMoves(start);
                        if (moves == null) {
                            System.out.println("No piece on " + square + ".");
                            break;
                        }

                        Set<ChessPosition> highlights = new HashSet<>();
                        highlights.add(start);
                        for (var move : moves) {
                            highlights.add(move.getEndPosition());
                        }

                        renderBoard(currentGame, currentTeamColor, highlights);
                    }
                    break;
                case "leave":
                    state = LOGGED_IN;
                    ws.leave(authTokens.getFirst(), currentGame.gameID(), currentTeamColor, observing);
                    currentGame = null;
                    observing = false;
                    break;
                case "redraw":
                    var gameList = serverFacade.listGames(authTokens.getFirst());
                    for (var game : gameList.games()) {
                        if (game.gameID() == currentGame.gameID()) {
                            renderBoard(currentGame, currentTeamColor, null);
                        }
                    }
                    break;
                default:
                    System.out.println("Invalid input. Please try again.");
            }
        } catch (Exception ex) {
            printException(ex);
        }
    }

    private HashSet<GameData> getGameList() throws ResponseException {
        return serverFacade.listGames(authTokens.getFirst()).games();
    }

    private GameData getGame(int gameID) throws ResponseException {
        var gameList = getGameList();
        int count = 1;
        for (var game : gameList) {
            if (count++ == gameID) {
                return game;
            }
        }
        return null;
    }

    private void renderBoard(GameData gameData, ChessGame.TeamColor teamColor,
                             Collection<ChessPosition> spacesToHighlight) {
        ChessBoard board = gameData.game().getBoard();
        // First row
        printFirstAndLastRow(teamColor);
        for (int displayRow = 1; displayRow < 9; displayRow++) {
            int row = (teamColor == WHITE) ? 9 - displayRow : displayRow;
            StringBuilder sb = new StringBuilder();
            for (int displayCol = 0; displayCol < 10; displayCol++) {
                int col = (teamColor == WHITE) ? displayCol : 9 - displayCol;
                String bgColor = ((row + col) % 2 == 0)
                        ? SET_BG_COLOR_WHITE
                        : SET_BG_COLOR_BLACK;
                // Format for row numbers on sides of board
                if (col == 0 || col == 9) {
                    sb.append(SET_BG_COLOR_MAGENTA)
                            .append(SET_TEXT_COLOR_WHITE)
                            .append(" ")
                            .append(row)
                            .append(" ");
                    continue;
                }
                ChessPiece piece = board.getPiece(new ChessPosition(row, col));
                // If no piece, add a blank square
                if (spacesToHighlight != null) {
                    if (spacesToHighlight.contains(new ChessPosition(row, col))) {
                        sb.append(((row + col) % 2 == 0) ? SET_BG_COLOR_LIGHT_GREEN:SET_BG_COLOR_DARK_GREEN);
                    } else {
                        sb.append(bgColor);
                    }
                } else {
                    sb.append(bgColor);
                }
                if (piece == null) {
                    sb.append("   ");
                } else {

                    // Render each piece according to the correct bg color and team color
                    if (board.getPiece(new ChessPosition(row, col)).getTeamColor() == WHITE) {
                        sb.append(bgColor).append(SET_TEXT_COLOR_RED);
                    } else {
                        sb.append(bgColor).append(SET_TEXT_COLOR_BLUE);
                    }
                    sb.append(" ")
                            .append(board.getPiece(new ChessPosition(row, col)).toString())
                            .append(" ");
                }
            }
            // Reset the bg color so the board doesn't stretch across entire screen
            sb.append(RESET_BG_COLOR);
            System.out.println(sb);
        }
        // Last row
        printFirstAndLastRow(teamColor);
    }

    private void printFirstAndLastRow(ChessGame.TeamColor teamColor) {
        StringBuilder sb = new StringBuilder();
        if (teamColor == WHITE) {
            sb.append(SET_BG_COLOR_MAGENTA)
                    .append(SET_TEXT_COLOR_WHITE)
                    .append("    A  B  C  D  E  F  G  H    ")
                    .append(RESET_BG_COLOR)
                    .append("\n");
        } else {
            sb.append(SET_BG_COLOR_MAGENTA)
                    .append(SET_TEXT_COLOR_WHITE)
                    .append("    H  G  F  E  D  C  B  A    ")
                    .append(RESET_BG_COLOR)
                    .append("\n");
        }
        System.out.print(sb);
    }

    private void printException(Exception ex) {
        if (ex instanceof ResponseException) {
            switch (((ResponseException) ex).code()) {
                case ClientError:
                    System.out.println("I'm sorry, something about your input was incorrect. Please try again.");
                    break;
                case ServerError:
                    System.out.println("I'm sorry, the server experienced an error. Please try again.");
                    break;
            }
        } else {
            System.out.println("I'm sorry, the system experienced an error. Please try again.");
        }
    }

    private static void waitForServer() throws InterruptedException {
        var address = new InetSocketAddress("localhost", 8080);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);

        while (System.nanoTime() < deadline) {
            try (var socket = new Socket()) {
                socket.connect(address, 250);
                return;
            } catch (IOException e) {
                Thread.sleep(250);
            }
        }

    }

    private void printServerUpdate(Runnable printUpdate) {
        synchronized (consoleLock) {
            if (promptVisible) {
                System.out.print("\r" + ERASE_LINE);
            }

            printUpdate.run();

            if (promptVisible) {
                renderPrompt();
            }
        }
    }

    @Override
    public void notify(NotificationMessage notification) {
        printServerUpdate(() -> {
            StringBuilder sb = new StringBuilder();
            sb.append(SET_TEXT_COLOR_YELLOW)
                    .append("\n[Notification] >>> ")
                    .append(notification.getMessage())
                    .append(RESET_TEXT_COLOR)
                    .append("\n");
            System.out.print(sb);
        });
    }

    @Override
    public void loadGame(GameData game) {
        printServerUpdate(() -> {
            currentGame = game;
            renderBoard(game, currentTeamColor, null);
        });
    }

    @Override
    public void showError(String errorMessage) {
        printServerUpdate(() -> {
            StringBuilder sb = new StringBuilder();
            sb.append(SET_TEXT_COLOR_RED)
                    .append("\n[Error] >>> ")
                    .append(errorMessage)
                    .append(RESET_TEXT_COLOR)
                    .append("\n");
            System.out.print(sb);
        });
    }

    public void renderPrompt() {
        if (state == IN_GAME) {
            if (currentGame.game().getTeamTurn() == WHITE) {
                System.out.printf("[%s] (WHITE's turn) >>> ", state);
            } else {
                System.out.printf("[%s] (BLACK's turn) >>> ", state);
            }
        } else {
            System.out.printf("[%s] >>> ", state);
        }
    }
}
