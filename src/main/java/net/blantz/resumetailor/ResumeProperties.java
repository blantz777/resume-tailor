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

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Resume Tailor's settings ({@code resume.*}).
 *
 * @param gatewayUrl the router's gateway to the node whose model is asked
 * @param model the model that reads, tailors and writes
 * @param numCtx its context window, as every client of that model sends it
 * @param think how much it thinks first ("low", "medium", "high", "true", "false" or blank)
 * @param timeoutSeconds how long one answer may take
 * @param keepMinutes how long what a person made is kept, in memory only
 * @param maxKept how many works are kept at once
 * @param maxPageBytes the largest job posting page taken from a link
 * @param fetchTimeoutSeconds how long to wait for that page
 */
@ConfigurationProperties(prefix = "resume")
public record ResumeProperties(
    @DefaultValue("http://localhost:8080/ollama/ultra128") String gatewayUrl,
    @DefaultValue("gpt-oss:120b") String model,
    @DefaultValue("32768") int numCtx,
    @DefaultValue("low") String think,
    @DefaultValue("600") long timeoutSeconds,
    @DefaultValue("60") long keepMinutes,
    @DefaultValue("20") int maxKept,
    @DefaultValue("2000000") long maxPageBytes,
    @DefaultValue("20") long fetchTimeoutSeconds) {}
