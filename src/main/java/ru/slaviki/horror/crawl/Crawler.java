package ru.slaviki.horror.crawl;

/** Есть у каждого Player: хочет ли он ползти. Как Shift в ваниле, решает клиент, а можно ли - проверяют обе стороны. */
public interface Crawler {
	boolean slaviki$wantsCrawl();

	void slaviki$setWantsCrawl(boolean crawl);
}
