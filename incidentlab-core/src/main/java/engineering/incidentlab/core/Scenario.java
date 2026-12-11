package engineering.incidentlab.core;
public enum Scenario {
 SC_01_HTTP_RETRY("SC-01","Repeated idempotency key"),SC_02_KAFKA_DUPLICATE("SC-02","Duplicate Kafka event"),SC_03_LOST_RESPONSE("SC-03","Response lost after COMMIT"),SC_04_CONCURRENT_DEBITS("SC-04","100 concurrent transfers");
 private final String id,description;Scenario(String id,String description){this.id=id;this.description=description;}
 public String id(){return id;}public String description(){return description;}
 public static Scenario parse(String id){for(var s:values())if(s.id.equals(id))return s;throw new IllegalArgumentException("Unknown scenario: "+id);}
}
