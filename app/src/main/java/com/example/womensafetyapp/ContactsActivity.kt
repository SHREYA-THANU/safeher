package com.example.womensafetyapp

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class ContactsActivity : AppCompatActivity() {

    private lateinit var etName: EditText
    private lateinit var etPhone: EditText
    private lateinit var tvEmpty: TextView
    private lateinit var lvContacts: ListView
    private val contacts = mutableListOf<EmergencyContact>()
    private lateinit var adapter: ContactsAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_contacts)

        etName = findViewById(R.id.etContactName)
        etPhone = findViewById(R.id.etContactPhone)
        tvEmpty = findViewById(R.id.tvEmptyContacts)
        lvContacts = findViewById(R.id.lvContacts)

        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }

        adapter = ContactsAdapter()
        lvContacts.adapter = adapter

        findViewById<Button>(R.id.btnAddContact).setOnClickListener {
            val name = etName.text.toString()
            val phone = etPhone.text.toString().trim()
            if (phone.isEmpty() || phone.none { it.isDigit() }) {
                Toast.makeText(this, "Enter a valid phone number", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (EmergencyContactsStore.addContact(this, name, phone)) {
                etName.text.clear()
                etPhone.text.clear()
                refreshContacts()
                Toast.makeText(this, "Contact added", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Contact already exists", Toast.LENGTH_SHORT).show()
            }
        }

        refreshContacts()
    }

    private fun refreshContacts() {
        contacts.clear()
        contacts.addAll(EmergencyContactsStore.getContacts(this))
        adapter.notifyDataSetChanged()
        tvEmpty.visibility = if (contacts.isEmpty()) View.VISIBLE else View.GONE
        lvContacts.visibility = if (contacts.isEmpty()) View.GONE else View.VISIBLE
    }

    private inner class ContactsAdapter :
        ArrayAdapter<EmergencyContact>(this, R.layout.item_contact, contacts) {

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(context)
                .inflate(R.layout.item_contact, parent, false)

            val contact = contacts[position]
            view.findViewById<TextView>(R.id.tvContactName).text = contact.name
            view.findViewById<TextView>(R.id.tvContactPhone).text = contact.phone
            view.findViewById<Button>(R.id.btnDeleteContact).setOnClickListener {
                EmergencyContactsStore.removeContact(this@ContactsActivity, contact.phone)
                refreshContacts()
                Toast.makeText(this@ContactsActivity, "Contact removed", Toast.LENGTH_SHORT).show()
            }
            return view
        }
    }
}
