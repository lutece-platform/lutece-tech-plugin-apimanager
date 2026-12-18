/*
 * Copyright (c) 2002-2026, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 * License 1.0
 */
package fr.paris.lutece.plugins.apimanager.service.openapi;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Reads the operations of an OpenAPI 3 document, already parsed as a map (the form stored on the API, see Api#getOpenapi).
 */
public final class OpenApiReader
{
    private static final List<String> METHODS = List.of( "get", "post", "put", "delete", "patch", "head", "options" );
    private static final String SSE_MEDIA_TYPE = "text/event-stream";

    private OpenApiReader( )
    {
    }

    /**
     * The operations whose path starts with a base path, with their path relative to it.
     *
     * @param mapSpec
     *            the OpenAPI document
     * @param strBasePath
     *            the base path of the import in the spec (ex. /platform/agent/api), empty for all the paths
     * @return the operations, in the order of the document
     * @throws IllegalArgumentException
     *             if the document has no paths
     */
    public static List<OpenApiOperation> read( final Map<String, Object> mapSpec, final String strBasePath )
    {
        final Map<String, Object> paths = map( mapSpec == null ? null : mapSpec.get( "paths" ) );
        if ( paths.isEmpty( ) )
        {
            throw new IllegalArgumentException( "The OpenAPI document has no paths" );
        }
        final String base = normalizeBase( strBasePath );
        final List<OpenApiOperation> operations = new ArrayList<>( );
        for ( final Map.Entry<String, Object> path : paths.entrySet( ) )
        {
            final String strPath = path.getKey( );
            if ( !base.isEmpty( ) && !strPath.equals( base ) && !strPath.startsWith( base + "/" ) )
            {
                continue;
            }
            final String relative = strPath.substring( base.length( ) ).isEmpty( ) ? "/" : strPath.substring( base.length( ) );
            final Map<String, Object> item = map( path.getValue( ) );
            for ( final String method : METHODS )
            {
                final Map<String, Object> operation = map( item.get( method ) );
                if ( !item.containsKey( method ) )
                {
                    continue;
                }
                final Map<String, Map<String, Object>> parameters = new LinkedHashMap<>( );
                addPathParameters( parameters, item.get( "parameters" ) );
                addPathParameters( parameters, operation.get( "parameters" ) );
                operations.add( new OpenApiOperation( method.toUpperCase( Locale.ROOT ), relative, (String) operation.get( "operationId" ),
                        list( operation.get( "tags" ) ).stream( ).map( Objects::toString ).collect( Collectors.toList( ) ), isSse( operation ),
                        parameters ) );
            }
        }
        return operations;
    }

    /**
     * The path of the backend the operations are sent to: path of the first server of the document, followed by the base path.
     *
     * @param mapSpec
     *            the OpenAPI document
     * @param strBasePath
     *            the base path of the import in the spec
     * @return the backend path, ending with /
     */
    public static String getBackendBasePath( final Map<String, Object> mapSpec, final String strBasePath )
    {
        String serverPath = "";
        final List<Object> servers = list( mapSpec == null ? null : mapSpec.get( "servers" ) );
        if ( !servers.isEmpty( ) )
        {
            final Object url = map( servers.get( 0 ) ).get( "url" );
            if ( url != null )
            {
                try
                {
                    serverPath = Objects.toString( URI.create( url.toString( ) ).getPath( ), "" );
                }
                catch( final IllegalArgumentException e )
                {
                    serverPath = "";
                }
            }
        }
        final String path = ( "/" + serverPath + normalizeBase( strBasePath ) + "/" ).replaceAll( "/+", "/" );
        return path;
    }

    private static String normalizeBase( final String strBasePath )
    {
        if ( strBasePath == null || strBasePath.isBlank( ) || "/".equals( strBasePath.trim( ) ) )
        {
            return "";
        }
        final String base = strBasePath.trim( ).replaceAll( "/+$", "" );
        return base.startsWith( "/" ) ? base : "/" + base;
    }

    private static boolean isSse( final Map<String, Object> operation )
    {
        return map( operation.get( "responses" ) ).values( ).stream( ).anyMatch( response -> map( map( response ).get( "content" ) ).containsKey( SSE_MEDIA_TYPE ) );
    }

    private static void addPathParameters( final Map<String, Map<String, Object>> parameters, final Object listParameters )
    {
        for ( final Object parameter : list( listParameters ) )
        {
            final Map<String, Object> p = map( parameter );
            if ( "path".equals( p.get( "in" ) ) && p.get( "name" ) != null )
            {
                parameters.put( p.get( "name" ).toString( ), map( p.get( "schema" ) ) );
            }
        }
    }

    @SuppressWarnings( "unchecked" )
    static Map<String, Object> map( final Object object )
    {
        return object instanceof Map ? (Map<String, Object>) object : Map.of( );
    }

    @SuppressWarnings( "unchecked" )
    static List<Object> list( final Object object )
    {
        return object instanceof Collection ? new ArrayList<>( (Collection<Object>) object ) : List.of( );
    }
}
