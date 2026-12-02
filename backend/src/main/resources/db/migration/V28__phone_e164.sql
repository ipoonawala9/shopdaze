-- Account phones now carry their country code; the ones saved so far are all Indian.
update users set phone = '+91' || phone where phone ~ '^[6-9][0-9]{9}$';
