/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.testfixture.http.server.reactive.bootstrap;

import java.io.File;

import org.apache.catalina.Context;
import org.apache.catalina.LifecycleException;
import org.apache.catalina.startup.Tomcat;

import org.springframework.http.server.reactive.ServletHttpHandlerAdapter;
import org.springframework.http.server.reactive.TomcatHttpHandlerAdapter;
import org.springframework.util.Assert;

/**
 * @author Rossen Stoyanchev
 */
public class TomcatHttpServer extends AbstractHttpServer {

	private final String baseDir;

	private final Class<?> wsListener;

	private String contextPath = "";

	private String servletMapping = "/";

	private Tomcat tomcatServer;

	private Context rootContext;


	/**
	 * Create a new Tomcat HTTP server using the {@code java.io.tmpdir} JVM
	 * system property as the {@code baseDir}.
	 * @since 5.2
	 */
	public TomcatHttpServer() {
		this(new File(System.getProperty("java.io.tmpdir")).getAbsolutePath());
	}

	public TomcatHttpServer(String baseDir) {
		this(baseDir, null);
	}

	public TomcatHttpServer(String baseDir, Class<?> wsListener) {
		Assert.notNull(baseDir, "Base dir must not be null");
		this.baseDir = baseDir;
		this.wsListener = wsListener;
	}


	public void setContextPath(String contextPath) {
		this.contextPath = contextPath;
	}

	public void setServletMapping(String servletMapping) {
		this.servletMapping = servletMapping;
	}


	@Override
	protected void initServer() throws Exception {
		this.tomcatServer = new Tomcat();
		this.tomcatServer.setBaseDir(baseDir);
		this.tomcatServer.setHostname(getHost());
		this.tomcatServer.setPort(getPort());
		// Bind to the loopback address instead of the wildcard address (see AbstractHttpServer).
		this.tomcatServer.getConnector().setProperty("address", getHost());

		ServletHttpHandlerAdapter servlet = initServletAdapter();

		File base = new File(System.getProperty("java.io.tmpdir"));
		this.rootContext = this.tomcatServer.addContext(this.contextPath, base.getAbsolutePath());
		Tomcat.addServlet(this.rootContext, "httpHandlerServlet", servlet).setAsyncSupported(true);
		this.rootContext.addServletMapping(this.servletMapping, "httpHandlerServlet", false);
		if (wsListener != null) {
			this.rootContext.addApplicationListener(wsListener.getName());
		}
	}

	private ServletHttpHandlerAdapter initServletAdapter() {
		return new TomcatHttpHandlerAdapter(resolveHttpHandler());
	}


	@Override
	protected void startInternal() throws LifecycleException {
		this.tomcatServer.start();
		// Tomcat.start() returns normally even if the context failed to start,
		// in which case every request would be answered with a bare 404.
		Assert.state(this.rootContext.getState().isAvailable(), () ->
				"Tomcat context failed to start (state: %s); see the log for the cause"
						.formatted(this.rootContext.getState()));
		setPort(this.tomcatServer.getConnector().getLocalPort());
	}

	@Override
	protected void stopInternal() throws Exception {
		this.tomcatServer.stop();
		this.tomcatServer.destroy();
	}

	@Override
	protected void resetInternal() {
		this.tomcatServer = null;
		this.rootContext = null;
	}

}
