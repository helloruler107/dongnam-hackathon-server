package com.eudero.gano.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.eudero.maplib.EudMapView

class MapFragment : Fragment() {
    private var map: EudMapView? = null

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val m = EudMapView(requireContext())
        m.onAddRequested = { p ->
            startActivity(Intent(requireContext(), PostActivity::class.java)
                .putExtra("lat", p.latitude).putExtra("lon", p.longitude))
        }
        map = m
        return m
    }
    override fun onResume() { super.onResume(); map?.onResume(); map?.enableMyLocation() }
    override fun onPause() { map?.onPause(); super.onPause() }
    override fun onHiddenChanged(hidden: Boolean) { if (!hidden) map?.enableMyLocation() }
    override fun onDestroyView() { map?.onDestroy(); map = null; super.onDestroyView() }
}
