# Payment service runbook

## Overview
The payment service charges cards, stores the result and publishes an event for the order service. It runs as three instances behind a load balancer. The on-call engineer owns the first response, and the payments team owns the code. Card numbers are never stored here. The bank provider keeps them and returns a token.

## Deploying and rolling back
Deploy one instance at a time and wait for its health check before continuing. If the error rate rises above 2% in the first ten minutes, roll back. To roll back, open the release page, choose the previous version and select Redeploy. Database migrations are backward compatible, so a rollback never needs a schema change.

## Database connections run out
The API returns PAY-1001. You see "Connection is not available" in the log, and every request takes 30 seconds before it fails. Check how many connections are active. If all of them are in use, find out whether a recent release changed the pool size or added a slow query inside a transaction.

As a first step, restore the previous pool size. Do not raise it above 50 for each instance, because the database accepts 200 connections in total and other services share them.

If the pool size did not change, look for transactions that stay open while the code calls the bank. A slow bank then holds a database connection for the whole call. Move the bank call outside the transaction, and release the connection before waiting for the network.

After recovery, watch the pool for 30 minutes. Usage should stay below 80%. Record the cause and the final pool size in the incident ticket.

## Bank provider is slow or down
The API returns PAY-2001, and requests to the bank time out after five seconds. Look at the provider status page first. If the provider has an outage, turn on the queue mode flag, so that new payments are accepted and charged later. Tell customer support that confirmations will be delayed. Turn the flag off only after the provider has been stable for 15 minutes.

## Customer was charged twice
The nightly check reports PAY-3001. This usually means that a client retried without an idempotency key. Find both charges by order number, confirm that the amounts match, and refund the later one from the back office. Never refund from the database. Tell support when the refund is done, because the customer sees it only after three to five days.

## Certificates and API keys
The bank certificate expires every year in March. An expired certificate appears as PAY-2002 and a TLS handshake failure on every request. Upload the new certificate to the secret store and restart the instances one at a time. API keys rotate every 90 days, and both the old and the new key work for 24 hours.

## Kafka events are missing
If orders stay in "waiting for payment" although the charge succeeded, the event was not published and the log shows PAY-4001. Check the outbox table for rows older than one minute. Restart the outbox publisher, which sends the remaining rows in order. Consumers ignore duplicates, so sending an event again is safe.

## Who to contact
Between 08:00 and 20:00, contact the payments team channel. At night, page the on-call engineer. For a suspected leak of card data, call the security team immediately and do not delete any logs.
