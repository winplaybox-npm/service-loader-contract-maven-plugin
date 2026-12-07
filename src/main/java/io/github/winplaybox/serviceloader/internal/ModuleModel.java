package io.github.winplaybox.serviceloader.internal;

import java.util.List;
import java.util.Map;

/**
 * The service-related parts of a {@code module-info.class}.
 *
 * @param name     module name
 * @param uses     binary names of used services
 * @param provides service binary name to provider binary names, in declaration order
 */
public record ModuleModel(String name, List<String> uses, Map<String, List<String>> provides) {
}
