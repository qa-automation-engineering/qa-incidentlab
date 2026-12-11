package engineering.incidentlab.core;
import java.util.UUID;
public record TransferEvent(UUID eventId, UUID transferId, String sourceAccountId, String targetAccountId, long amountMinorUnits, String currency, String correlationId) {
 public TransferEvent { if(eventId==null || transferId==null || sourceAccountId==null || targetAccountId==null || sourceAccountId.equals(targetAccountId) || amountMinorUnits<=0 || !"RUB".equals(currency)) throw new IllegalArgumentException("Invalid transfer event"); }
}
