package com.example.parkapp

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import android.graphics.BitmapFactory


class MapsActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var mMap: GoogleMap
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var carMarker: Marker? = null

    companion object {
        private const val TAG = "MapsActivity"
        private const val LOCATION_PERMISSION_REQUEST_CODE = 1001
        private const val PREFS_NAME = "parkapp_prefs"
        private const val PREF_LAT = "latitude"
        private const val PREF_LNG = "longitude"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_maps)

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        // Initialize map fragment
        val mapFragment = supportFragmentManager
            .findFragmentById(R.id.map) as SupportMapFragment
        mapFragment.getMapAsync(this)

        // Button to mark parked location
        val btnParkedHere = findViewById<Button>(R.id.btnParkedHere)
        btnParkedHere.setOnClickListener {
            moveCarToCurrentLocationAndSave()
        }
    }

    override fun onMapReady(googleMap: GoogleMap) {
        mMap = googleMap

        // Try to restore saved car location (bonus)
        val saved = restoreSavedLocation()
        if (saved != null) {
            placeCarMarker(saved)
            Log.d(TAG, "Restored saved car location: $saved")
            Toast.makeText(this, "Restored saved location: ${saved.latitude}, ${saved.longitude}", Toast.LENGTH_SHORT).show()
        } else {
            Log.d(TAG, "No saved car location found")
        }

        // Check permission and show current location
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED) {
            enableMyLocation()
        } else {
            requestLocationPermissionWithRationaleIfNeeded()
        }
    }

    private fun enableMyLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) return

        try {
            mMap.isMyLocationEnabled = true
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException enabling my-location: ${e.message}")
        }

        // Move camera to last known location if available
        fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
            location?.let {
                val current = LatLng(it.latitude, it.longitude)
                mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(current, 18f))
                Log.d(TAG, "Centered map on current location: $current")
            } ?: run {
                Log.d(TAG, "lastLocation was null")
            }
        }
    }

    private fun requestLocationPermissionWithRationaleIfNeeded() {
        val permission = Manifest.permission.ACCESS_FINE_LOCATION
        if (ActivityCompat.shouldShowRequestPermissionRationale(this, permission)) {
            // Show a rationale dialog
            AlertDialog.Builder(this)
                .setTitle("Location permission needed")
                .setMessage("This app needs location permission to show your current location and let you save where you parked.")
                .setPositiveButton("OK") { _, _ ->
                    ActivityCompat.requestPermissions(this, arrayOf(permission), LOCATION_PERMISSION_REQUEST_CODE)
                }
                .setNegativeButton("Cancel", null)
                .show()
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(permission), LOCATION_PERMISSION_REQUEST_CODE)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Location permission granted", Toast.LENGTH_SHORT).show()
                enableMyLocation()
            } else {
                // Permission denied; show a message
                AlertDialog.Builder(this)
                    .setTitle("Permission denied")
                    .setMessage("Location permission was denied. The app cannot show your current location without it.")
                    .setPositiveButton("OK", null)
                    .show()
            }
        }
    }

    private fun moveCarToCurrentLocationAndSave() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) {
            requestLocationPermissionWithRationaleIfNeeded()
            return
        }

        fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
            location?.let {
                val latLng = LatLng(it.latitude, it.longitude)
                placeCarMarker(latLng)
                saveLocation(latLng)
                Toast.makeText(this, "Saved parked location: ${latLng.latitude}, ${latLng.longitude}", Toast.LENGTH_SHORT).show()
                Log.d(TAG, "Saved parked location: $latLng")
            } ?: run {
                Toast.makeText(this, "Unable to get current location. Make sure location is enabled.", Toast.LENGTH_LONG).show()
                Log.w(TAG, "lastLocation returned null when trying to save")
            }
        }.addOnFailureListener { ex ->
            Toast.makeText(this, "Error getting location: ${ex.message}", Toast.LENGTH_LONG).show()
            Log.e(TAG, "Error getting lastLocation", ex)
        }
    }

    private fun placeCarMarker(latLng: LatLng) {
        carMarker?.remove()

        // Decode the PNG into a Bitmap so Maps API can handle it
        val bitmap = BitmapFactory.decodeResource(resources, R.drawable.car_icon)

        val markerOptions = MarkerOptions()
            .position(latLng)
            .title("Parked car")
            .icon(BitmapDescriptorFactory.fromBitmap(bitmap))

        carMarker = mMap.addMarker(markerOptions)
        mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(latLng, 18f))
    }

    // Save location in named SharedPreferences so it can be accessed anywhere in the app
    private fun saveLocation(latLng: LatLng) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        prefs.edit().apply {
            putString(PREF_LAT, latLng.latitude.toString())
            putString(PREF_LNG, latLng.longitude.toString())
            apply()
        }
        Log.d(TAG, "Location saved to prefs: ${latLng.latitude}, ${latLng.longitude}")
    }

    // Restore location from named SharedPreferences (returns null if none saved)
    private fun restoreSavedLocation(): LatLng? {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val lat = prefs.getString(PREF_LAT, null)?.toDoubleOrNull() ?: return null
        val lng = prefs.getString(PREF_LNG, null)?.toDoubleOrNull() ?: return null
        return LatLng(lat, lng)
    }
}
