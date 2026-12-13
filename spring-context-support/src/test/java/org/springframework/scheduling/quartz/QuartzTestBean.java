/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.scheduling.quartz;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * @author Rob Harrop
 */
public class QuartzTestBean {

	private final AtomicInteger importCount = new AtomicInteger();

	private final AtomicInteger exportCount = new AtomicInteger();


	public void doImport() {
		importCount.incrementAndGet();
	}

	public void doExport() {
		exportCount.incrementAndGet();
	}

	public int getImportCount() {
		return importCount.get();
	}

	public int getExportCount() {
		return exportCount.get();
	}

}
