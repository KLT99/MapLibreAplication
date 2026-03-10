package com.klt.maplibreapplication;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.SearchView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import org.maplibre.android.MapLibre;
import org.maplibre.android.annotations.MarkerOptions;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.location.LocationComponent;
import org.maplibre.android.location.LocationComponentActivationOptions;
import org.maplibre.android.location.modes.CameraMode;
import org.maplibre.android.location.modes.RenderMode;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.LineString;
import org.maplibre.geojson.Point;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MbtilesActivity extends AppCompatActivity {
    private MapView mapView;
    private MapLibreMap mapLibreMap;
    private ProgressBar progressBar;
    private static final String MBTILES_NAME = "north-america_mexico.mbtiles";
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static final String STYLE_TEMPLATE = "{" +
            "  \"version\": 8," +
            "  \"sources\": {" +
            "    \"local-mbtiles\": {" +
            "      \"type\": \"vector\"," +
            "      \"url\": \"mbtiles://{RUTA_LOCAL}\"" +
            "    }" +
            "  }," +
            "  \"layers\": [ ... tus capas aquí ... ]" +
            "}";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);

        // 1. Inicializar MapLibre (No necesitas API Key si todo es local, pero pon una dummy si la pide)
        MapLibre.getInstance(this);
        setContentView(R.layout.activity_mbtiles);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        mapView = findViewById(R.id.mapView);
        progressBar = findViewById(R.id.mapProgressBar);
        FloatingActionButton btnGps = findViewById(R.id.btnGps);

        mapView.onCreate(savedInstanceState);

        btnGps.setOnClickListener(v -> {
            if (mapLibreMap != null && mapLibreMap.getStyle() != null) {
                enableLocationComponent(mapLibreMap.getStyle());
            }
        });

        checkAndPrepareMap();
    }

    private void checkAndPrepareMap() {
        File destinationFile = new File(getFilesDir(), MBTILES_NAME);

        // Si el archivo no existe o pesa 0 (copia fallida anterior)
        if (!destinationFile.exists() || destinationFile.length() == 0) {
            progressBar.setVisibility(View.VISIBLE);
            progressBar.setIndeterminate(true);

            executor.execute(() -> {
                boolean success = copyMapFromAssets(destinationFile);
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    if (success) {
                        loadMap(destinationFile);
                    } else {
                        Toast.makeText(this, "Error de espacio o copia", Toast.LENGTH_LONG).show();
                    }
                });
            });
        } else {
            loadMap(destinationFile);
        }
    }

    private boolean copyMapFromAssets(File outFile) {
        Log.d("MAPA_DEBUG", "Iniciando copia pesada (1.4GB)...");
        try (InputStream in = getAssets().open(MBTILES_NAME);
             OutputStream out = new FileOutputStream(outFile)) {

            byte[] buffer = new byte[1024 * 512]; // 512KB buffer
            int read;
            long totalCopiado = 0;

            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                totalCopiado += read;

                // Log cada 200MB para monitorear progreso
                if (totalCopiado % (1024 * 1024 * 200) == 0) {
                    Log.d("MAPA_DEBUG", "Progreso: " + (totalCopiado / (1024 * 1024)) + " MB");
                }
            }
            out.flush();
            Log.d("MAPA_DEBUG", "Copia exitosa. Total: " + totalCopiado + " bytes");
            return true;
        } catch (IOException e) {
            Log.e("MAPA_DEBUG", "Error crítico en copia: " + e.getMessage());
            if (outFile.exists()) outFile.delete(); // Borrar basura si falló
            return false;
        }
    }

    private void loadMap(File mbtilesFile) {
        // La ruta absoluta ya empieza con / (ej: /data/user/0/...)
        // El protocolo es mbtiles://
        // Resultado deseado: mbtiles:///data/user/0/...
        String pathConProtocolo = "mbtiles://" + mbtilesFile.getAbsolutePath();

        mapView.getMapAsync(map -> {
            this.mapLibreMap = map;

            String styleJson = "";
            try (InputStream is = getAssets().open("style.json")) {
                int size = is.available();
                byte[] buffer = new byte[size];
                is.read(buffer);
                styleJson = new String(buffer, StandardCharsets.UTF_8);
            } catch (IOException e) {
                Log.e("MAPA_DEBUG", "Error leyendo style.json", e);
            }

            // Asegúrate de que el String coincida exactamente con lo que tienes en el JSON
            String finalStyle = styleJson.replace("{RUTA_LOCAL}", mbtilesFile.getAbsolutePath());

            // Añadir este listener para monitorear el zoom en tiempo real
            map.addOnCameraMoveListener(() -> {
                double zoom = map.getCameraPosition().zoom;
                // Filtramos para que no sature el log, solo cada 0.5 de zoom
                //Log.d("MAPA_ZOOM", String.format("Zoom actual: %.2f", zoom));
            });

            map.setStyle(new Style.Builder().fromJson(finalStyle), style -> {
                Log.d("MAPA_DEBUG", "✅ Estilo aplicado");
                map.animateCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(19.4326, -99.1332), 5.0));
                setupSearch();
            });

            map.addOnMapClickListener(latLng -> {
                // Definimos un área de toque pequeña (sensibilidad)
                android.graphics.PointF pixel = map.getProjection().toScreenLocation(latLng);
                double tolerance = 10.0; // pixeles de margen
                android.graphics.RectF rect = new android.graphics.RectF(
                        pixel.x - (float)tolerance, pixel.y - (float)tolerance,
                        pixel.x + (float)tolerance, pixel.y + (float)tolerance
                );

                // Buscamos en la capa de POIs
                map.queryRenderedFeatures(rect, "poi_icons").forEach(feature -> {
                    if (feature.hasProperty("name")) {
                        String name = feature.getStringProperty("name");
                        String type = traducirCategoria(feature.getStringProperty("class"));

                        // Crear un marcador temporal para mostrar el InfoWindow
                        org.maplibre.android.annotations.MarkerOptions options =
                                new org.maplibre.android.annotations.MarkerOptions()
                                        .position(latLng)
                                        .title(name)
                                        .snippet(type);

                        // Si quieres limpiar marcadores previos antes de mostrar el nuevo:
                        map.clear();
                        map.addMarker(options).showInfoWindow(mapLibreMap, mapView);
                    }
                });
                return true;
            });
        });
    }

    // Método auxiliar para que no salga en inglés el nombre de la categoría
    private String traducirCategoria(String clase) {
        if (clase == null) return "Lugar";
        switch (clase) {
            case "bank": return "Banco";
            case "restaurant": return "Restaurante";
            case "school": return "Escuela";
            case "hospital": return "Hospital";
            case "police": return "Estación de Policía";
            case "fuel": return "Gasolinera";
            case "park": return "Parque";
            default: return clase.substring(0, 1).toUpperCase() + clase.substring(1);
        }
    }

    private void setupSearch() {
        SearchView searchView = findViewById(R.id.searchView);
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                buscarEnMapa(query);
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                return false;
            }
        });
    }

    private void buscarEnMapa(String nombreDestino) {
        if (mapLibreMap == null) return;
        if (progressBar != null) progressBar.setVisibility(View.VISIBLE);

        // 1. Definimos el área de búsqueda: Toda la pantalla actual
        // Esto es mucho más efectivo que querySourceFeatures para capas vectoriales
        List<Feature> allFeatures = mapLibreMap.queryRenderedFeatures(
                new android.graphics.RectF(0, 0, mapView.getWidth(), mapView.getHeight())
        );

        executor.execute(() -> {
            LatLng puntoEncontrado = null;
            String nombreReal = "";

            if (allFeatures != null) {
                Log.d("MAPA_DEBUG", "Analizando " + allFeatures.size() + " elementos visibles...");
                for (Feature feature : allFeatures) {
                    if (feature.hasProperty("name")) {
                        String name = feature.getProperty("name").getAsString();

                        if (name.toLowerCase().contains(nombreDestino.toLowerCase())) {
                            nombreReal = name;
                            // Extraer coordenadas
                            if (feature.geometry() instanceof Point) {
                                Point p = (Point) feature.geometry();
                                puntoEncontrado = new LatLng(p.latitude(), p.longitude());
                            } else if (feature.geometry() instanceof LineString) {
                                LineString ls = (LineString) feature.geometry();
                                puntoEncontrado = new LatLng(ls.coordinates().get(0).latitude(), ls.coordinates().get(0).longitude());
                            }

                            if (puntoEncontrado != null) break;
                        }
                    }
                }
            }

            LatLng finalPunto = puntoEncontrado;
            String finalNombre = nombreReal;
            mainHandler.post(() -> {
                if (progressBar != null) progressBar.setVisibility(View.GONE);
                if (finalPunto != null) {
                    // ESTO ES LO QUE HACE AL ENCONTRARLO:
                    animarYMarcar(finalPunto, finalNombre);
                    Toast.makeText(this, "Encontrado: " + finalNombre, Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "No se encontró '" + nombreDestino + "' en esta zona. Intenta acercarte más.", Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void animarYMarcar(LatLng posicion, String titulo) {
        mapLibreMap.clear(); // Limpia marcadores anteriores
        mapLibreMap.addMarker(new MarkerOptions()
                .position(posicion)
                .title("Resultado")
                .snippet(titulo));

        mapLibreMap.animateCamera(CameraUpdateFactory.newLatLngZoom(posicion, 16));
    }


    private void enableLocationComponent(@NonNull Style loadedMapStyle) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 100);
            return;
        }
        LocationComponent locationComponent = mapLibreMap.getLocationComponent();
        locationComponent.activateLocationComponent(LocationComponentActivationOptions.builder(this, loadedMapStyle).build());
        locationComponent.setLocationComponentEnabled(true);
        locationComponent.setCameraMode(CameraMode.TRACKING);
        locationComponent.setRenderMode(RenderMode.COMPASS);
    }

    // Ciclo de vida (Omitidos por brevedad, manten los que ya tenías)
    @Override protected void onStart() { super.onStart(); mapView.onStart(); }
    @Override protected void onResume() { super.onResume(); mapView.onResume(); }
    @Override protected void onPause() { super.onPause(); mapView.onPause(); }
    @Override protected void onStop() { super.onStop(); mapView.onStop(); }
    @Override protected void onDestroy() { super.onDestroy(); executor.shutdown(); if (mapView != null) mapView.onDestroy(); }
    @Override public void onLowMemory() { super.onLowMemory(); mapView.onLowMemory(); }
}