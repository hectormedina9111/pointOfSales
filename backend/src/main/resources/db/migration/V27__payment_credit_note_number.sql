-- The number of the credit note a payment used, kept on the payment itself. The note may have been issued by another
-- store and reach this one later by sync, so the ticket printed at the moment of payment cannot depend on finding it.
ALTER TABLE payment ADD COLUMN credit_note_number VARCHAR(60);

UPDATE payment p
SET credit_note_number = n.number
FROM credit_note n
WHERE n.id = p.credit_note_id;
