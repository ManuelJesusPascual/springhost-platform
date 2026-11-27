package com.springhost.api.config;

import io.github.cdimascio.dotenv.Dotenv;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Configuration
public class DotenvConfig {

    @Bean
    public DataSource dataSource() {
        Dotenv dotenv = Dotenv.configure()
                .directory("./")  // tu root del proyecto
                .ignoreIfMissing()
                .load();

        String url = dotenv.get("DB_URL", "jdbc:postgresql://localhost:5432/springhost");
        String username = dotenv.get("DB_USERNAME", "springhost");
        String password = dotenv.get("DB_PASSWORD");

        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setUrl(url);
        ds.setUsername(username);
        ds.setPassword(password);
        ds.setDriverClassName("org.postgresql.Driver");

        System.out.println("✅ DataSource configurado con URL: " + url);
        return ds;
    }
}
