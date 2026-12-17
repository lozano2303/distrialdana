package co.distrialdana.quotes.infrastructure;

import java.time.Instant;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import co.distrialdana.quotes.OrderDeliveryConfirmed;
import co.distrialdana.quotes.OrderPaid;
import co.distrialdana.quotes.OrderPlaced;
import co.distrialdana.quotes.QuoteCancelled;
import co.distrialdana.quotes.QuoteMessagesUnread;
import co.distrialdana.quotes.QuoteReturnedToCart;
import co.distrialdana.quotes.QuoteOfferExpired;
import co.distrialdana.quotes.QuoteOfferOverdue;
import co.distrialdana.quotes.QuotePriced;
import co.distrialdana.quotes.QuoteReleased;
import co.distrialdana.quotes.QuoteRequested;
import co.distrialdana.quotes.QuoteReviewExpired;
import co.distrialdana.quotes.QuoteReviewOverdue;
import co.distrialdana.quotes.QuoteTaken;
import co.distrialdana.quotes.application.QuoteEvents;
import co.distrialdana.quotes.domain.AdvisorCancelReason;
import co.distrialdana.quotes.domain.Order;
import co.distrialdana.quotes.domain.Quote;

/** Los eventos del módulo: salen por el Outbox, solo si la transacción se confirma (ADR-002). */
@Component
class ModuleQuoteEvents implements QuoteEvents {

	private final ApplicationEventPublisher events;

	ModuleQuoteEvents(ApplicationEventPublisher events) {
		this.events = events;
	}

	@Override
	public void requested(Quote quote, String businessName) {
		events.publishEvent(new QuoteRequested(UUID.randomUUID(), quote.quoteId(), quote.number(), quote.agencyId(),
				businessName, quote.totalBoxes()));
	}

	@Override
	public void taken(Quote quote) {
		events.publishEvent(
				new QuoteTaken(UUID.randomUUID(), quote.quoteId(), quote.number(), quote.agencyId(), quote.advisorId()));
	}

	@Override
	public void released(Quote quote, String businessName, UUID releasedBy) {
		events.publishEvent(new QuoteReleased(UUID.randomUUID(), quote.quoteId(), quote.number(), quote.agencyId(),
				businessName, quote.totalBoxes(), releasedBy));
	}

	@Override
	public void priced(Quote quote) {
		events.publishEvent(new QuotePriced(UUID.randomUUID(), quote.quoteId(), quote.number(), quote.requestedBy(),
				quote.amounts().total()));
	}

	@Override
	public void cancelled(Quote quote, String businessName) {
		cancelled(quote, businessName, null, null);
	}

	@Override
	public void cancelledByAdvisor(Quote quote, String businessName, AdvisorCancelReason reason, String note) {
		cancelled(quote, businessName, reason.code(), note);
	}

	private void cancelled(Quote quote, String businessName, String advisorReason, String note) {
		events.publishEvent(new QuoteCancelled(UUID.randomUUID(), quote.quoteId(), quote.number(), businessName,
				quote.advisorId(), quote.customerId(), quote.requestedBy(), advisorReason, note));
	}

	@Override
	public void returnedToCart(Quote quote, String businessName) {
		events.publishEvent(new QuoteReturnedToCart(UUID.randomUUID(), quote.quoteId(), quote.number(), businessName,
				quote.advisorId()));
	}

	@Override
	public void ordered(Order order, Quote quote, String businessName) {
		events.publishEvent(new OrderPlaced(UUID.randomUUID(), order.orderId(), order.number(), quote.quoteId(),
				quote.advisorId(), businessName, order.total(), order.paymentMethod().code()));
	}

	@Override
	public void paid(Order order, Quote quote, String businessName) {
		events.publishEvent(new OrderPaid(UUID.randomUUID(), order.orderId(), order.number(), quote.quoteId(),
				quote.advisorId(), quote.requestedBy(), businessName));
	}

	@Override
	public void deliveryConfirmed(Order order, Quote quote, String advisorName) {
		events.publishEvent(new OrderDeliveryConfirmed(UUID.randomUUID(), order.orderId(), order.number(),
				quote.requestedBy(), advisorName));
	}

	@Override
	public void reviewOverdue(Quote quote, String businessName, int reminder, Instant remindedAt) {
		events.publishEvent(new QuoteReviewOverdue(UUID.randomUUID(), quote.quoteId(), quote.number(),
				quote.agencyId(), businessName, quote.advisorId(), reminder, remindedAt,
				quote.deadlines().reviewExpiresAt()));
	}

	@Override
	public void reviewExpired(Quote quote, String businessName) {
		events.publishEvent(new QuoteReviewExpired(UUID.randomUUID(), quote.quoteId(), quote.number(), businessName,
				quote.advisorId(), quote.requestedBy()));
	}

	@Override
	public void offerOverdue(Quote quote, Instant remindedAt) {
		events.publishEvent(new QuoteOfferOverdue(UUID.randomUUID(), quote.quoteId(), quote.number(),
				quote.requestedBy(), remindedAt, quote.deadlines().offerExpiresAt()));
	}

	@Override
	public void offerExpired(Quote quote, String businessName) {
		events.publishEvent(new QuoteOfferExpired(UUID.randomUUID(), quote.quoteId(), quote.number(), businessName,
				quote.advisorId(), quote.requestedBy()));
	}

	@Override
	public void messagesUnread(Quote quote, String businessName, UUID recipientId, boolean toCustomer) {
		events.publishEvent(new QuoteMessagesUnread(UUID.randomUUID(), quote.quoteId(), quote.number(), businessName,
				recipientId, toCustomer));
	}

}
