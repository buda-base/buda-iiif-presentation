package io.bdrc.iiif.presentation;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

import javax.servlet.DispatcherType;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.support.SpringBootServletInitializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;

import io.bdrc.auth.AuthProps;
import io.bdrc.auth.rdf.RdfAuthModel;
import io.bdrc.auth.rdf.Subscribers;
import io.bdrc.iiif.presentation.IPCacheImpl;
import io.bdrc.iiif.presentation.resservices.ServiceCache;

@SpringBootApplication
@Configuration
@EnableAutoConfiguration
@Primary
@ComponentScan(basePackages = { "io.bdrc.iiif" })

public class SpringBootIIIFPres extends SpringBootServletInitializer {

    public final static Logger log = LoggerFactory.getLogger(SpringBootIIIFPres.class.getName());

    public static void main(String[] args) throws Exception {
        log.info("SpringBootIIIFPres is initializing");
        final String configPath = System.getProperty("iiifpres.configpath");
        try {
            InputStream input = SpringBootIIIFPres.class.getClassLoader().getResourceAsStream("iiifpres.properties");
            Properties props = new Properties();
            props.load(input);
            try {
                InputStream is = new FileInputStream("/etc/buda/share/shared-private.properties");
                props.load(is);
                is = new FileInputStream(configPath + "iiifpres.properties");
                props.load(is);
                is.close();

            } catch (Exception ex) {
                // do nothing, continue props initialization
            }
            AuthProps.init(props);
            if ("true".equals(props.getProperty("authEnabled")) && !isInChina()) {
                RdfAuthModel.init();
                Subscribers.init();
                Subscribers.setCache(new IPCacheImpl());
            }
            log.info("SpringBootIIIFPres has loaded properties");

        } catch (IOException e) {
            // TODO Auto-generated catch block
            e.printStackTrace();
        }

        log.info("SpringBootIIIFPres has been properly initialized");
        SpringApplication.run(SpringBootIIIFPres.class, args);
    }

    public static boolean isInChina() {
        String val = AuthProps.getProperty("serverLocation");
        if (val != null) {
            if (val.equals("china")) {
                return true;
            }
        }
        return false;
    }

    @Bean
    public FilterRegistrationBean<CommonHeadersFilter> commonHeadersFilter() {
        final FilterRegistrationBean<CommonHeadersFilter> reg = new FilterRegistrationBean<>(new CommonHeadersFilter());
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE);
        reg.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ERROR);
        return reg;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void afterStartup() {
        ServiceCache.init();
        if ("true".equals(AuthProps.getProperty("useAuth"))) {
            log.info("Ldspdi updates auth data...");
            RdfAuthModel.init();
        }
    }

}
