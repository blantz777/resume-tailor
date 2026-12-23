/*
 * Copyright (C) 2026 Brian Lantz
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */
package net.blantz.resumetailor;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.blantz.appcommons.GuardedFetcher;
import net.blantz.cloudchat.CloudHttp;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the app: one model, one worker, one store of works. */
@Configuration
public class ResumeConfig {

  /** Creates the configuration; Spring calls this. */
  public ResumeConfig() {}

  @Bean
  Model model(final ResumeProperties settings, final ObjectMapper mapper) {
    return new OllamaModel(settings, new CloudHttp(mapper));
  }

  @Bean(destroyMethod = "shutdown")
  ExecutorService worker() {
    return Executors.newSingleThreadExecutor();
  }

  @Bean
  Works works(final Model model, final ResumeProperties settings, final ExecutorService worker) {
    return new Works(
        new ResumeParser(model),
        new Tailor(model),
        new LetterWriter(model),
        worker,
        Clock.systemUTC(),
        Duration.ofMinutes(settings.keepMinutes()),
        settings.maxKept());
  }

  @Bean
  JobSource jobSource(final ResumeProperties settings) {
    return new JobSource(
        new GuardedFetcher(
            settings.maxPageBytes(), Duration.ofSeconds(settings.fetchTimeoutSeconds())));
  }
}
