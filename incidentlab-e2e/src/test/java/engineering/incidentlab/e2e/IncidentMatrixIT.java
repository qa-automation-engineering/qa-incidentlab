package engineering.incidentlab.e2e;

import tools.jackson.databind.json.JsonMapper;
import engineering.incidentlab.core.*;
import engineering.incidentlab.transfer.TransferApplication;
import engineering.incidentlab.projection.ProjectionApplication;
import eu.rekawek.toxiproxy.model.ToxicDirection;
import org.apache.kafka.clients.admin.*;
import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.serialization.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.ToxiproxyContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.Testcontainers;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

/** Eight real service/fault combinations. Deliberate defects must be detected, not hidden. */
class IncidentMatrixIT {
 static final JsonMapper JSON=JsonMapper.builder().build();
 static final PostgreSQLContainer<?> PG=new PostgreSQLContainer<>("postgres:16-alpine")
   .withDatabaseName("incidentlab").withUsername("incidentlab").withPassword("isolated-test-only");
 static final KafkaContainer KAFKA=new KafkaContainer(DockerImageName.parse("apache/kafka:3.9.1"))
   .withEnv("KAFKA_LISTENERS","PLAINTEXT://:9092,BROKER://:9093,CONTROLLER://:9094");
 static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
 static final String TOPIC="incidentlab-transfers";
 static JdbcTemplate db;
 record Case(String scenario,String variant,Invariant target) {}
 static final List<Case> CASES=List.of(
  new Case("SC-01","correct",null),new Case("SC-01","no-idempotency",Invariant.INV_02_IDEMPOTENCY),
  new Case("SC-02","correct",null),new Case("SC-02","duplicate-event",Invariant.INV_04_EVENT_DEDUP),
  new Case("SC-03","correct",null),new Case("SC-03","lost-ack-retry",Invariant.INV_02_IDEMPOTENCY),
  new Case("SC-04","correct",null),new Case("SC-04","unsafe-concurrency",Invariant.INV_05_NONNEGATIVE));

 @BeforeAll static void start() throws Exception {
  PG.start(); KAFKA.start();
  db=new JdbcTemplate(new DriverManagerDataSource(PG.getJdbcUrl(),PG.getUsername(),PG.getPassword()));
  try(var admin=AdminClient.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG,KAFKA.getBootstrapServers()))){
   admin.createTopics(List.of(new NewTopic(TOPIC,1,(short)1))).all().get(30,TimeUnit.SECONDS);
  }
 }
 @AfterAll static void stop(){KAFKA.stop();PG.stop();}
 @TestFactory Stream<DynamicTest> matrix(){
  int repeats=Integer.getInteger("incidentlab.repeat",3);
  assertTrue(repeats>=1&&repeats<=100,"Repeat count must be 1..100");
  String scenario=System.getProperty("incidentlab.scenario","");
  String variant=System.getProperty("incidentlab.variant","");
  var selected=CASES.stream().filter(c->scenario.isEmpty()||scenario.equals(c.scenario()))
    .filter(c->variant.isEmpty()||variant.equals(c.variant())).toList();
  assertFalse(selected.isEmpty(),"No matching matrix combination");
  return selected.stream().flatMap(c->java.util.stream.IntStream.rangeClosed(1,repeats)
    .mapToObj(i->DynamicTest.dynamicTest(c.scenario()+"/"+c.variant()+"/"+i,()->execute(c,i))));
 }
 static ServletWebServerApplicationContext app(Class<?> type,String variant){
  return (ServletWebServerApplicationContext)new SpringApplicationBuilder(type).run(
   "--server.port=0","--spring.main.banner-mode=off","--logging.level.root=WARN",
   "--spring.datasource.url="+PG.getJdbcUrl(),"--spring.datasource.username="+PG.getUsername(),
   "--spring.datasource.password="+PG.getPassword(),"--spring.datasource.hikari.maximum-pool-size=16",
   "--spring.kafka.bootstrap-servers="+KAFKA.getBootstrapServers(),
   "--spring.kafka.producer.key-serializer="+StringSerializer.class.getName(),
   "--spring.kafka.producer.value-serializer="+StringSerializer.class.getName(),
   "--spring.kafka.consumer.key-deserializer="+StringDeserializer.class.getName(),
   "--spring.kafka.consumer.value-deserializer="+StringDeserializer.class.getName(),
   "--spring.kafka.consumer.group-id=projection-"+UUID.randomUUID(),
   "--spring.kafka.consumer.auto-offset-reset=latest","--spring.kafka.consumer.enable-auto-commit=false",
   "--spring.kafka.listener.ack-mode=record","--incidentlab.lab-enabled=true",
   "--incidentlab.outbox-delay-ms=100","--incidentlab.fault-variant="+variant);
 }
 static void execute(Case c,int repeat) throws Exception {
  String run=UUID.randomUUID().toString();
  Path evidence=Path.of("target","evidence",c.scenario()+"-"+c.variant()+"-"+repeat+"-"+run);
  Files.createDirectories(evidence);
  var traces=new CopyOnWriteArrayList<Map<String,Object>>();
  Map<String,Object> fault=new LinkedHashMap<>();
  fault.put("scenario",c.scenario());fault.put("variant",c.variant());fault.put("confirmed",false);
  try {
   db.execute("DROP SCHEMA IF EXISTS bank_transfer CASCADE");
   db.execute("DROP SCHEMA IF EXISTS bank_projection CASCADE");
   String transferVariant=c.variant().equals("duplicate-event")?"correct":c.variant();
   String projectionVariant=c.variant().equals("duplicate-event")?"duplicate-event":"correct";
   try(var transfer=app(TransferApplication.class,transferVariant);
       var projection=app(ProjectionApplication.class,projectionVariant)){
    int port=transfer.getWebServer().getPort();
    // Wait until Kafka listener assignment, then seed an independent baseline.
    var registry=projection.getBean(org.springframework.kafka.config.KafkaListenerEndpointRegistry.class);
    await(()->registry.getListenerContainers().stream().allMatch(l->
      l.getAssignedPartitions()!=null&&!l.getAssignedPartitions().isEmpty()),30,"Kafka assignment");
    long balance=c.scenario().equals("SC-04")?1000:100000;
    db.update("INSERT INTO bank_transfer.accounts(account_id,balance_minor) VALUES('ACCOUNT-A',?),('ACCOUNT-B',0)",balance);
    db.update("INSERT INTO bank_projection.balances(account_id,balance_minor) VALUES('ACCOUNT-A',?),('ACCOUNT-B',0)",balance);
    var initial=balances("bank_transfer.accounts");
    write(evidence,"db-before.json",snapshot());
    String key="request-"+run;
    if(c.scenario().equals("SC-01")){
     assertEquals(201,post(port,key,traces).statusCode());
     assertEquals(c.target()==null?200:201,post(port,key,traces).statusCode());
     fault.put("confirmed",traces.size()==2);
     fault.put("mechanism","Two real HTTP requests with identical idempotency key and payload");
    }else if(c.scenario().equals("SC-02")){
     assertEquals(201,post(port,key,traces).statusCode());
     await(()->count("bank_transfer.outbox WHERE published_at IS NULL")==0,30,"outbox publication");
     String payload=db.queryForObject("SELECT payload FROM bank_transfer.outbox LIMIT 1",String.class);
     try(var producer=producer()){
      producer.send(new ProducerRecord<>(TOPIC,run,payload)).get(15,TimeUnit.SECONDS);
      producer.send(new ProducerRecord<>(TOPIC,run,payload)).get(15,TimeUnit.SECONDS);
     }
     await(()->db.queryForObject("SELECT COALESCE(MAX(delivery_count),0) FROM bank_projection.processed_events",Integer.class)>=3,30,"duplicate delivery");
     fault.put("confirmed",true);fault.put("mechanism","Three Kafka deliveries of the same eventId");
    }else if(c.scenario().equals("SC-03")){
     Testcontainers.exposeHostPorts(port);
     try(var toxi=new ToxiproxyContainer(DockerImageName.parse("ghcr.io/shopify/toxiproxy:2.9.0"))){
      toxi.start();
      var proxy=toxi.getProxy("host.testcontainers.internal",port);
      proxy.toxics().timeout("hold-ack",ToxicDirection.DOWNSTREAM,0);
      var uri=URI.create("http://"+toxi.getHost()+":"+proxy.getProxyPort()+"/api/v1/transfers");
      var pending=HTTP.sendAsync(request(uri,key),HttpResponse.BodyHandlers.ofString());
      await(()->count("bank_transfer.transfers")==1,15,"database commit before response loss");
      assertFalse(pending.isDone(),"Response escaped before fault activation");
      proxy.setConnectionCut(true);
      assertThrows(Exception.class,()->pending.get(15,TimeUnit.SECONDS));
      traces.add(Map.of("key",key,"uri",uri.toString(),"transportFailure",true,"commitObservedBeforeCut",true));
      fault.put("confirmed",true);fault.put("mechanism","Toxiproxy downstream blocked; JDBC COMMIT observed; TCP connection cut");
     }
     assertEquals(c.target()==null?200:201,post(port,key,traces).statusCode());
    }else{
     ExecutorService pool=Executors.newFixedThreadPool(100);
     var gate=new CountDownLatch(1);
     try{
      var futures=new ArrayList<Future<?>>();
      for(int i=0;i<100;i++){final int index=i;
       futures.add(pool.submit(()->{try{gate.await();post(port,key+"-"+index,traces);}
        catch(Exception e){throw new CompletionException(e);}}));
      }
      gate.countDown();
      for(var future:futures)future.get(45,TimeUnit.SECONDS);
     }finally{pool.shutdownNow();}
     long admitted=traces.stream().filter(t->Integer.valueOf(201).equals(t.get("status"))).count();
     if(c.target()==null)assertEquals(1,admitted,"Exactly one debit can spend the seeded balance");
     else assertTrue(admitted>=2,"Controlled concurrency defect must admit overlapping debits");
     fault.put("confirmed",traces.size()==100);fault.put("mechanism","100 HTTP workers released by one latch");
    }
    await(()->count("bank_transfer.outbox WHERE published_at IS NULL")==0
      &&count("bank_transfer.transfers")==count("bank_projection.processed_events"),45,"projection processing barrier");
    var observation=observation(initial);
    var verdict=new InvariantChecker().check(observation);
    write(evidence,"http.json",traces);write(evidence,"db-after.json",snapshot());
    write(evidence,"kafka.json",kafkaRecords(run));write(evidence,"fault.json",fault);
    write(evidence,"observation.json",observation);write(evidence,"verdict.json",verdict);
    write(evidence,"metadata.json",Map.of("runId",run,"scenario",c.scenario(),"variant",c.variant(),
      "repeat",repeat,"mode","FULL-E2E","timestamp",Instant.now().toString(),
      "revision",System.getProperty("incidentlab.revision","unversioned"),
      "reproduce","python scripts/reproduce.py "+c.scenario()+" "+c.variant()+" --repeat 1"));
    Files.writeString(evidence.resolve("report.md"),"# QA IncidentLab\n\n"+c.scenario()+" / "+c.variant()
      +"\n\nObserved verdict: "+verdict.status()+"\n\nExpected: "+(c.target()==null?"PASS":"FAIL ("+c.target()+")")
      +"\n\nFault confirmed: "+fault.get("confirmed")+"\n",StandardCharsets.UTF_8);
    manifest(evidence);
    assertEquals(true,fault.get("confirmed"));
    assertEquals(c.target()==null?InvariantChecker.Status.PASS:InvariantChecker.Status.FAIL,verdict.status());
    if(c.target()!=null)assertTrue(verdict.findings().stream().anyMatch(f->f.invariant()==c.target()&&f.status()==InvariantChecker.Status.FAIL));
   }
  }catch(Throwable failure){
   write(evidence,"failure.json",Map.of("type",failure.getClass().getName(),"message",String.valueOf(failure.getMessage()),"status","INCONCLUSIVE"));
   manifest(evidence);throw failure;
  }
 }
 static HttpRequest request(URI uri,String key){
  return HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20))
   .header("Content-Type","application/json").header("Idempotency-Key",key)
   .POST(HttpRequest.BodyPublishers.ofString("{\"sourceAccountId\":\"ACCOUNT-A\",\"targetAccountId\":\"ACCOUNT-B\",\"amountMinorUnits\":1000,\"currency\":\"RUB\"}")).build();
 }
 static HttpResponse<String> post(int port,String key,List<Map<String,Object>> traces) throws Exception {
  var response=HTTP.send(request(URI.create("http://127.0.0.1:"+port+"/api/v1/transfers"),key),HttpResponse.BodyHandlers.ofString());
  traces.add(Map.of("key",key,"status",response.statusCode(),"body",response.body()));
  assertTrue(Set.of(200,201,422).contains(response.statusCode()),"Unexpected HTTP response: "+response.statusCode()+" "+response.body());
  return response;
 }
 static long count(String table){return db.queryForObject("SELECT COUNT(*) FROM "+table,Long.class);}
 static Map<String,Long> balances(String table){
  var result=new TreeMap<String,Long>();
  db.query("SELECT account_id,balance_minor FROM "+table,rs->{result.put(rs.getString(1),rs.getLong(2));});
  return result;
 }
 static Observation observation(Map<String,Long> initial){
  var ledger=db.query("SELECT transfer_id::text,account_id,delta_minor FROM bank_transfer.ledger",
   (rs,n)->new Observation.LedgerLine(rs.getString(1),rs.getString(2),rs.getLong(3)));
  // Correlation id is the original caller key, retained even by deliberately broken idempotency.
  var calls=db.query("SELECT o.payload,t.request_hash,t.transfer_id::text FROM bank_transfer.transfers t JOIN bank_transfer.outbox o USING(transfer_id)",
   (rs,n)->{try{return new Observation.TransferCall(JSON.readTree(rs.getString(1)).get("correlationId").asString(),
      rs.getString(2),rs.getString(3),true);}catch(Exception e){throw new IllegalStateException(e);}});
  var events=db.query("SELECT event_id::text,effect_count FROM bank_projection.processed_events",
   (rs,n)->new Observation.AppliedEvent(rs.getString(1),rs.getInt(2)));
  return new Observation(initial,balances("bank_transfer.accounts"),ledger,calls,events,balances("bank_projection.balances"),true,true);
 }
 static Map<String,Object> snapshot(){
  var result=new LinkedHashMap<String,Object>();
  for(String table:List.of("bank_transfer.accounts","bank_transfer.transfers","bank_transfer.ledger",
   "bank_transfer.outbox","bank_projection.balances","bank_projection.processed_events"))
    result.put(table,db.queryForList("SELECT * FROM "+table).stream().map(row->{
     var normalized=new LinkedHashMap<String,Object>(row);
     normalized.replaceAll((column,value)->value instanceof java.sql.Timestamp t?t.toInstant().toString():value);
     return normalized;
    }).toList());
  return result;
 }
 static KafkaProducer<String,String> producer(){
  return new KafkaProducer<>(Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,KAFKA.getBootstrapServers(),
   ProducerConfig.ACKS_CONFIG,"all"),new StringSerializer(),new StringSerializer());
 }
 static List<Map<String,Object>> kafkaRecords(String run){
  var result=new ArrayList<Map<String,Object>>();
  try(var consumer=new KafkaConsumer<String,String>(Map.of(
    ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,KAFKA.getBootstrapServers(),
    ConsumerConfig.GROUP_ID_CONFIG,"evidence-"+run,ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,"earliest",
    ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG,false),new StringDeserializer(),new StringDeserializer())){
   var partitions=consumer.partitionsFor(TOPIC).stream()
    .map(p->new org.apache.kafka.common.TopicPartition(TOPIC,p.partition())).toList();
   consumer.assign(partitions);consumer.seekToBeginning(partitions);
   var ends=consumer.endOffsets(partitions);long deadline=System.nanoTime()+Duration.ofSeconds(20).toNanos();
   while(System.nanoTime()<deadline){
    for(var r:consumer.poll(Duration.ofMillis(200)))
     result.add(Map.of("topic",r.topic(),"partition",r.partition(),"offset",r.offset(),"key",String.valueOf(r.key()),"payload",r.value()));
    if(partitions.stream().allMatch(p->consumer.position(p)>=ends.get(p)))return result;
   }
   throw new AssertionError("Kafka evidence capture timed out");
  }
 }
 static void await(BooleanSupplier condition,int seconds,String description) throws Exception {
  long until=System.nanoTime()+Duration.ofSeconds(seconds).toNanos();
  while(System.nanoTime()<until){if(condition.getAsBoolean())return;Thread.sleep(100);}
  throw new AssertionError("Timed out: "+description);
 }
 static void write(Path path,String name,Object value) throws Exception {
  JSON.writerWithDefaultPrettyPrinter().writeValue(path.resolve(name).toFile(),value);
 }
 static void manifest(Path path) throws Exception {
  StringBuilder hashes=new StringBuilder();
  try(var files=Files.list(path)){
   for(var f:files.filter(Files::isRegularFile).filter(f->!f.getFileName().toString().equals("SHA256SUMS")).sorted().toList())
    hashes.append(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f))))
      .append("  ").append(f.getFileName()).append("\n");
  }
  Files.writeString(path.resolve("SHA256SUMS"),hashes,StandardCharsets.UTF_8);
 }
}
