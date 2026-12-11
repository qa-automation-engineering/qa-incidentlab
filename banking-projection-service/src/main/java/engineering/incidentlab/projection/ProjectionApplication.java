package engineering.incidentlab.projection;
import org.springframework.boot.SpringApplication;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.boot.autoconfigure.SpringBootApplication;
@SpringBootApplication @EnableKafka
public class ProjectionApplication {public static void main(String[] args){SpringApplication.run(ProjectionApplication.class,args);}}
