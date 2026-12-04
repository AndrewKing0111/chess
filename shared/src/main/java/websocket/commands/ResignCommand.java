package websocket.commands;

public class ResignCommand extends UserGameCommand {

    private boolean observing;

    public ResignCommand(CommandType commandType, String authToken, Integer gameID, boolean observer) {
        super(commandType, authToken, gameID);
        this.observing = observer;
    }

    public boolean isObserving() {
        return observing;
    }
}
