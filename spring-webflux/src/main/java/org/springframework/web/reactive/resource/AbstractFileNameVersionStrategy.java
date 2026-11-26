/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.reactive.resource;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.Nullable;

import org.springframework.util.StringUtils;

/**
 * Abstract base class for filename suffix based {@link VersionStrategy}
 * implementations, for example, "static/myresource-version.js".
 *
 * @author Rossen Stoyanchev
 * @author Brian Clozel
 * @since 5.0
 */
public abstract class AbstractFileNameVersionStrategy implements VersionStrategy {

	protected final Log logger = LogFactory.getLog(getClass());


	@Override
	public @Nullable String extractVersion(String requestPath) {
		int fileNameStart = requestPath.lastIndexOf('/') + 1;
		int extensionStart = requestPath.lastIndexOf('.');
		if (extensionStart <= fileNameStart) {
			return null;
		}
		int versionStart = requestPath.lastIndexOf('-', extensionStart) + 1;
		return (versionStart > fileNameStart && versionStart < extensionStart ?
				requestPath.substring(versionStart, extensionStart) : null);
	}

	@Override
	public String removeVersion(String requestPath, String version) {
		String versionString = "-" + version;
		int index = requestPath.lastIndexOf(versionString);
		if (index != -1) {
			return requestPath.substring(0, index) + requestPath.substring(index + versionString.length());
		}
		return requestPath;
	}

	@Override
	public String addVersion(String requestPath, String version) {
		String baseFilename = StringUtils.stripFilenameExtension(requestPath);
		String extension = StringUtils.getFilenameExtension(requestPath);
		return (baseFilename + '-' + version + '.' + extension);
	}

}
